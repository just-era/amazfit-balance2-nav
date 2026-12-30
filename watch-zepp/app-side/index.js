import { BaseSideService } from '@zeppos/zml/base-side'

const LOCAL_NAV_URL = 'http://127.0.0.1:8765/nav'
const LOCAL_MAP_URL = 'http://127.0.0.1:8765/map.png'

let lastSentMapSeq = -1
let transferringMap = false
let transferStartedAt = 0
let mapSlot = 0
let mapPushTimer = null

AppSideService(
  BaseSideService({
    onInit() {
      console.log('Amazfit Nav Side Service initialized')
      lastSentMapSeq = -1
      transferringMap = false
      if (mapPushTimer) {
        clearTimeout(mapPushTimer)
        mapPushTimer = null
      }
    },

    onRequest(req, res) {
      if (req && req.method === 'GET_NAV') {
        const watchMapSeq = typeof req.mapSeq === 'number' ? req.mapSeq : -1
        const zoom = typeof req.zoom === 'number' ? req.zoom : 16
        const northUp = req.northUp === 0 || req.northUp === 1 ? req.northUp : -1
        this.handleGetNav(res, watchMapSeq, zoom, northUp)
      } else {
        res(null, { ok: false, error: 'Unknown method' })
      }
    },

    async handleGetNav(res, watchMapSeq, zoom, northUp) {
      try {
        const northParam = northUp === 0 || northUp === 1 ? '&northUp=' + northUp : ''
        const response = await fetch({
          url: LOCAL_NAV_URL + '?zoom=' + zoom + northParam,
          method: 'GET'
        })

        if (response.status && response.status >= 400) {
          res(null, { ok: false, error: 'HTTP ' + response.status })
          return
        }

        let body = null
        if (typeof response.body === 'string') {
          body = JSON.parse(response.body)
        } else if (response.body && typeof response.body === 'object') {
          body = response.body
        }

        if (!body) {
          res(null, { ok: false, error: 'Respons HP kosong' })
          return
        }

        res(null, { ok: true, data: body })

        const serverSeq = typeof body.mapSeq === 'number' ? body.mapSeq : 0
        if (watchMapSeq === 0 && lastSentMapSeq > 0) {
          lastSentMapSeq = -1
        }
        const now = Date.now()
        if (transferringMap && now - transferStartedAt > 15000) {
          transferringMap = false
        }
        if (serverSeq > 0 && serverSeq > lastSentMapSeq && !transferringMap && !mapPushTimer) {
          mapPushTimer = setTimeout(() => {
            mapPushTimer = null
            if (!transferringMap) {
              this.pushMapToWatch(serverSeq)
            }
          }, 180)
        }
      } catch (err) {
        const msg = err && err.message ? err.message : String(err)
        res(null, {
          ok: false,
          error: 'HP: ' + msg.slice(0, 26)
        })
      }
    },

    pushMapToWatch(seq) {
      transferringMap = true
      transferStartedAt = Date.now()
      mapSlot = (mapSlot + 1) % 2
      const rawName = 'navmap_' + mapSlot + '.png'
      const rawPath = 'data://download/' + rawName
      const tgaPath = 'data://download/navmap_' + mapSlot + '_c.png'

      const task = this.download(LOCAL_MAP_URL + '?v=' + seq, {
        filePath: rawName,
        timeout: 5000
      })

      task.onSuccess = async () => {
        try {
          await this.convert({
            filePath: rawPath,
            targetFilePath: tgaPath
          })
          const sendTask = this.sendFile(tgaPath, {
            type: 'map',
            seq: String(seq)
          })
          sendTask.on('change', (e) => {
            const st = e && e.data ? e.data.readyState : ''
            if (st === 'transferred') {
              lastSentMapSeq = seq
              transferringMap = false
            } else if (st === 'error' || st === 'canceled') {
              transferringMap = false
            }
          })
        } catch (err) {
          transferringMap = false
        }
      }

      task.onFail = () => {
        transferringMap = false
      }
    },

    onRun() {},

    onDestroy() {
      transferringMap = false
      if (mapPushTimer) {
        clearTimeout(mapPushTimer)
        mapPushTimer = null
      }
    }
  })
)

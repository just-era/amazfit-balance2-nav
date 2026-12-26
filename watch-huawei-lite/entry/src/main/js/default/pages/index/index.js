import device from '@system.device'
import brightness from '@system.brightness'
import vibrator from '@system.vibrator'
import { P2pClient, Message, Builder } from '../../common/wearengine'

// Package name & SHA-256 fingerprint of your Android Companion app (without colons).
// Update PHONE_FINGERPRINT with your Android keystore SHA-256 from AppGallery Connect.
const PHONE_PKG_NAME = 'id.amazfit.navcompanion'
const PHONE_FINGERPRINT = '7E85A88D2DE3CD6AA37D88A5EA8A9083BB51876C4496AD02CFC934B61701BF7E'

function formatDistance(meters) {
  if (meters === null || meters === undefined || isNaN(meters)) return '--'
  if (meters >= 1000) return (meters / 1000).toFixed(1) + ' km'
  return Math.round(meters) + ' m'
}

function formatEta(seconds) {
  if (!seconds || isNaN(seconds) || seconds <= 0) return '--'
  const mins = Math.max(1, Math.round(seconds / 60))
  if (mins >= 60) {
    return Math.floor(mins / 60) + 'j ' + (mins % 60) + 'm'
  }
  return mins + ' mnt'
}

export default {
  data: {
    isRect: false,
    scrW: '466px',
    scrH: '466px',
    topH: '112px',
    topPadX: '64px',
    topPadTop: '18px',
    topTextW: '264px',
    speedLeft: '16px',
    midY: '204px',
    zoomLeft: '396px',
    zoomTop: '174px',
    botH: '104px',
    botTop: '362px',
    botDividerTop: '359px',
    botPadX: '54px',
    botInnerW: '358px',
    metricW: '116px',
    hasMap: false,
    mapSrc: '',
    distTurn: 'Siap',
    streetName: 'Buka app Android',
    etaText: '-- mnt',
    totalDistText: '-- km',
    speedText: '0 km/j',
    statusText: 'Menghubungkan...',
    hasSpeedLimit: false,
    speedLimit: 0,
    speedLimitText: '',
    overspeed: false,
    dividerColor: '#00E5FF',
    speedSignBg: '#FFFFFF',
    speedSignText: '#0B0F14',
    speedColor: '#FFC107',
    zoom: 16,
    lastManeuver: '',
    lastAlertKey: '',
    lastOverspeedVibMs: 0
  },

  p2pClient: null,
  wearInitTimer: null,
  arrowDrawTimer: null,

  applyScreenGeometry(w, h, isCircle) {
    const sw = (w && w >= 240) ? Math.round(w) : 466
    const sh = (h && h >= 240) ? Math.round(h) : 466
    const rect = !isCircle && (sw !== sh)
    this.isRect = rect
    this.scrW = sw + 'px'
    this.scrH = sh + 'px'

    const topH = rect ? 104 : 112
    const topPadX = rect ? 16 : Math.round(sw * 0.14)
    const topPadTop = rect ? 8 : 18
    const topTextW = Math.max(140, sw - topPadX * 2 - 64)

    const botH = rect ? 96 : 104
    const botTop = sh - botH
    const botPadX = rect ? 14 : Math.round(sw * 0.12)
    const botInnerW = Math.max(180, sw - botPadX * 2)
    const metricW = Math.floor(botInnerW / 3)

    const midCenter = topH + Math.floor((botTop - topH) / 2)

    this.topH = topH + 'px'
    this.topPadX = topPadX + 'px'
    this.topPadTop = topPadTop + 'px'
    this.topTextW = topTextW + 'px'
    this.speedLeft = (rect ? 10 : 16) + 'px'
    this.midY = (midCenter - 29) + 'px'
    this.zoomLeft = (sw - 54 - (rect ? 10 : 16)) + 'px'
    this.zoomTop = (midCenter - 59) + 'px'
    this.botH = botH + 'px'
    this.botTop = botTop + 'px'
    this.botDividerTop = (botTop - 3) + 'px'
    this.botPadX = botPadX + 'px'
    this.botInnerW = botInnerW + 'px'
    this.metricW = metricW + 'px'
  },

  onInit() {
    // Auto-detect Huawei Watch Fit (rect 408x480) vs Watch GT / Watch (circle 466x466)
    try {
      device.getInfo({
        success: (info) => {
          if (info) {
            const isCircle = info.screenShape === 'circle'
            this.applyScreenGeometry(info.windowWidth || 466, info.windowHeight || 466, isCircle)
          }
        }
      })
    } catch (e) {}

    // Keep screen awake during navigation
    try {
      brightness.setKeepScreenOn({ keepScreenOn: true })
    } catch (e) {}

    this.initWearEngine()
  },

  onReady() {
    this.scheduleArrowDraw()
  },

  onShow() {
    this.scheduleArrowDraw()
  },

  scheduleArrowDraw() {
    this.drawManeuverArrow(this.lastManeuver || 'idle')
    if (this.arrowDrawTimer) {
      clearTimeout(this.arrowDrawTimer)
    }
    this.arrowDrawTimer = setTimeout(() => {
      this.arrowDrawTimer = null
      this.drawManeuverArrow(this.lastManeuver || 'idle')
    }, 180)
  },

  onDestroy() {
    if (this.wearInitTimer) {
      clearTimeout(this.wearInitTimer)
      this.wearInitTimer = null
    }
    if (this.arrowDrawTimer) {
      clearTimeout(this.arrowDrawTimer)
      this.arrowDrawTimer = null
    }
    try {
      brightness.setKeepScreenOn({ keepScreenOn: false })
    } catch (e) {}
    if (this.p2pClient) {
      try {
        this.p2pClient.unregisterReceiver({
          onSuccess: () => {}
        })
      } catch (e) {}
    }
  },

  initWearEngine() {
    try {
      this.p2pClient = new P2pClient()
      // Official Huawei wearengine.js queries getWearEngineVersion() asynchronously
      // inside new P2pClient(). Wait until version is populated before registering.
      let tries = 0
      const startWhenReady = () => {
        if (!this.p2pClient) return
        if (this.p2pClient.version === undefined && tries < 15) {
          tries++
          this.wearInitTimer = setTimeout(startWhenReady, 80)
          return
        }
        this.wearInitTimer = null
        this.registerWearReceiver()
      }
      this.wearInitTimer = setTimeout(startWhenReady, 120)
    } catch (e) {
      this.statusText = 'WearEngine tidak aktif'
    }
  },

  registerWearReceiver() {
    if (!this.p2pClient) return
    try {
      this.p2pClient.setPeerPkgName(PHONE_PKG_NAME)
      if (PHONE_FINGERPRINT && PHONE_FINGERPRINT.indexOf('YOUR_') !== 0) {
        this.p2pClient.setPeerFingerPrint(PHONE_FINGERPRINT)
      }

      this.p2pClient.registerReceiver({
        onSuccess: () => {
          this.statusText = 'Siap • Menunggu rute HP'
        },
        onFailure: (data, code) => {
          const detail = (data && data.data) ? data.data : (data || (code !== undefined ? 'kode ' + code : 'gagal'))
          this.statusText = 'WearEngine: ' + detail
        },
        onReceiveMessage: (data) => {
          if (!data) return
          if (data.isFileType && data.name) {
            // Received rendered AMOLED map file from Android companion
            this.mapSrc = data.name.indexOf('internal://') === 0 ? data.name : ('internal://app/' + data.name)
            this.hasMap = true
            return
          }
          const raw = typeof data === 'string' ? data : (data.message || '')
          if (!raw) return
          try {
            const nav = JSON.parse(raw)
            this.applyNavPayload(nav)
          } catch (e) {}
        }
      })
    } catch (e) {
      this.statusText = 'WearEngine err: ' + (e && e.message ? e.message : 'gagal')
    }
  },

  applyNavPayload(nav) {
    const limit = typeof nav.speedLimit === 'number' ? nav.speedLimit : 0
    const over = Boolean(nav.overspeed && limit > 0)
    this.speedLimit = limit
    this.hasSpeedLimit = limit > 0
    this.speedLimitText = limit > 0 ? String(limit) : ''
    this.overspeed = over
    this.dividerColor = over ? '#FF3B30' : '#1E344D'
    this.speedSignBg = over ? '#FFEBEE' : '#FFFFFF'
    this.speedSignText = over ? '#D50000' : '#0B0F14'
    this.speedColor = over ? '#FF3B30' : '#FFC107'
    if (typeof nav.zoom === 'number' && nav.zoom >= 14 && nav.zoom <= 18) {
      this.zoom = nav.zoom
    }

    if (over) {
      const now = Date.now()
      if (now - this.lastOverspeedVibMs > 15000) {
        this.lastOverspeedVibMs = now
        this.vibrateDouble()
      }
    }

    if (!nav.active) {
      this.distTurn = 'Siap'
      this.streetName = 'Pilih tujuan di HP'
      this.etaText = '--'
      this.totalDistText = '--'
      this.speedText = Math.round(nav.speedKmh || 0) + ' km/j'
      this.statusText = (nav.vehicle || 'Motor') + ' • Terhubung'
      if (this.lastManeuver !== 'idle') {
        this.lastManeuver = 'idle'
        this.drawManeuverArrow('idle')
      }
      return
    }

    const maneuver = nav.maneuver || 'straight'
    if (this.lastManeuver !== maneuver) {
      this.lastManeuver = maneuver
      this.drawManeuverArrow(maneuver)
    }

    this.distTurn = formatDistance(nav.distanceToTurn)
    this.streetName = nav.nextStreet || nav.streetName || 'Ikuti rute'
    this.etaText = formatEta(nav.etaSeconds)
    this.totalDistText = formatDistance(nav.totalDistance)
    this.speedText = Math.round(nav.speedKmh || 0) + ' km/j'
    this.statusText = (nav.vehicle || 'Nav') + (nav.arrivalTime ? ' • Tiba ' + nav.arrivalTime : ' • Aktif')

    this.checkTurnVibration(nav)
  },

  zoomIn() {
    if (this.zoom < 18) {
      this.zoom++
      this.sendZoomCommand(this.zoom)
    }
  },

  zoomOut() {
    if (this.zoom > 14) {
      this.zoom--
      this.sendZoomCommand(this.zoom)
    }
  },

  sendZoomCommand(z) {
    this.statusText = 'Zoom ' + z + 'x'
    if (!this.p2pClient) return
    try {
      const builder = new Builder()
      builder.setDescription(JSON.stringify({ cmd: 'zoom', zoom: z }))
      const msg = new Message()
      msg.builder = builder
      this.p2pClient.send(msg, {
        onSuccess: () => {},
        onFailure: () => {},
        onSendResult: () => {},
        onSendProgress: () => {}
      })
    } catch (e) {}
  },

  vibrateShort() {
    try {
      vibrator.vibrate({ mode: 'short' })
    } catch (e) {}
  },

  vibrateDouble() {
    this.vibrateShort()
    setTimeout(() => {
      this.vibrateShort()
    }, 350)
  },

  checkTurnVibration(nav) {
    const d = nav.distanceToTurn
    const stepKey = (nav.maneuver || '') + '_' + (nav.nextStreet || '')
    if (d <= 30 && this.lastAlertKey !== stepKey + '_30') {
      this.lastAlertKey = stepKey + '_30'
      this.vibrateShort()
    } else if (d > 30 && d <= 100 && this.lastAlertKey !== stepKey + '_100' && this.lastAlertKey !== stepKey + '_30') {
      this.lastAlertKey = stepKey + '_100'
      this.vibrateShort()
    }
  },

  drawManeuverArrow(maneuver) {
    try {
      const el = (this.$refs && this.$refs.arrowCanvas) ||
        (typeof this.$element === 'function' ? this.$element('arrowCanvas') : null)
      if (!el || typeof el.getContext !== 'function') return
      const ctx = el.getContext('2d')
      if (!ctx) return

      // Lite Wearable Canvas 2D: use fillRect instead of clearRect (blends with top HUD #0B0F14)
      ctx.fillStyle = '#0B0F14'
      ctx.fillRect(0, 0, 54, 54)
      ctx.strokeStyle = '#00FF88'
      ctx.fillStyle = '#00FF88'
      ctx.lineWidth = 5
      try {
        ctx.lineCap = 'round'
        ctx.lineJoin = 'round'
      } catch (e) {}

      const line = (x1, y1, x2, y2) => {
        ctx.beginPath()
        ctx.moveTo(x1, y1)
        ctx.lineTo(x2, y2)
        ctx.stroke()
      }

      if (maneuver === 'idle') {
        ctx.fillStyle = '#00E5FF'
        ctx.beginPath()
        ctx.arc(27, 27, 9, 0, Math.PI * 2)
        ctx.fill()
        return
      }
      if (maneuver === 'arrive') {
        ctx.strokeStyle = '#FFC107'
        line(15, 10, 15, 46)
        ctx.fillStyle = '#00FF88'
        ctx.fillRect(17, 10, 26, 17)
        return
      }
      if (maneuver === 'turn-left') {
        line(37, 44, 37, 23); line(37, 23, 11, 23); line(11, 23, 21, 13); line(11, 23, 21, 33)
        return
      }
      if (maneuver === 'turn-right') {
        line(17, 44, 17, 23); line(17, 23, 43, 23); line(43, 23, 33, 13); line(43, 23, 33, 33)
        return
      }
      if (maneuver === 'slight-left') {
        line(35, 44, 35, 29); line(35, 29, 15, 11); line(15, 11, 29, 11); line(15, 11, 15, 25)
        return
      }
      if (maneuver === 'slight-right') {
        line(19, 44, 19, 29); line(19, 29, 39, 11); line(39, 11, 25, 11); line(39, 11, 39, 25)
        return
      }
      if (maneuver === 'sharp-left') {
        line(37, 44, 37, 15); line(37, 15, 13, 37); line(13, 37, 13, 24); line(13, 37, 26, 37)
        return
      }
      if (maneuver === 'sharp-right') {
        line(17, 44, 17, 15); line(17, 15, 41, 37); line(41, 37, 41, 24); line(41, 37, 28, 37)
        return
      }
      if (maneuver === 'uturn') {
        line(39, 44, 39, 15); line(39, 15, 15, 15); line(15, 15, 15, 40); line(15, 40, 8, 31); line(15, 40, 23, 31)
        return
      }
      if (maneuver === 'roundabout') {
        ctx.beginPath()
        ctx.arc(27, 27, 12, 0, Math.PI * 2)
        ctx.stroke()
        line(27, 39, 27, 48); line(27, 15, 27, 6)
        return
      }

      // Default straight arrow
      line(27, 46, 27, 10); line(27, 10, 13, 24); line(27, 10, 41, 24)
    } catch (e) {}
  }
}

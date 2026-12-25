import { BasePage } from '@zeppos/zml/base-page'
import { createWidget, deleteWidget, widget, align, prop } from '@zos/ui'
import { rmSync } from '@zos/fs'
import { getDeviceInfo } from '@zos/device'
import {
  setPageBrightTime,
  resetPageBrightTime,
  pauseDropWristScreenOff,
  resetDropWristScreenOff
} from '@zos/display'
import { Vibrator } from '@zos/sensor'

let SCREEN_W = 480
let SCREEN_H = 480
try {
  const info = getDeviceInfo()
  if (info && info.width > 0) SCREEN_W = info.width
  if (info && info.height > 0) SCREEN_H = info.height
} catch (e) {}

const IS_SQUARE = SCREEN_W !== SCREEN_H
function s(v) {
  return Math.round((v * SCREEN_W) / 480)
}

function formatDistance(meters) {
  if (meters === null || meters === undefined || isNaN(meters)) return '--'
  if (meters >= 1000) {
    return (meters / 1000).toFixed(1) + ' km'
  }
  return Math.round(meters) + ' m'
}

function formatEta(seconds) {
  if (seconds === null || seconds === undefined || isNaN(seconds) || seconds <= 0) {
    return '--'
  }
  const mins = Math.max(1, Math.round(seconds / 60))
  if (mins >= 60) {
    const h = Math.floor(mins / 60)
    const m = mins % 60
    return h + 'j ' + m + 'm'
  }
  return mins + ' mnt'
}

function drawManeuverIcon(canvas, maneuver) {
  if (!canvas) return
  const sz = s(54)
  canvas.clear({ x: 0, y: 0, w: sz, h: sz })

  const GREEN = 0x00ff88
  const YELLOW = 0xffc107
  canvas.setPaint({ color: GREEN, line_width: Math.max(4, s(6)) })

  if (maneuver === 'idle') {
    canvas.drawCircle({ center_x: s(27), center_y: s(27), radius: s(8), color: 0x00e5ff })
    return
  }
  if (maneuver === 'arrive') {
    canvas.setPaint({ color: YELLOW, line_width: Math.max(3, s(5)) })
    canvas.drawLine({ x1: s(15), y1: s(10), x2: s(15), y2: s(46), color: YELLOW })
    canvas.drawRect({ x1: s(17), y1: s(10), x2: s(43), y2: s(27), color: GREEN })
    return
  }
  if (maneuver === 'turn-left') {
    canvas.drawLine({ x1: s(37), y1: s(44), x2: s(37), y2: s(23), color: GREEN })
    canvas.drawLine({ x1: s(37), y1: s(23), x2: s(11), y2: s(23), color: GREEN })
    canvas.drawLine({ x1: s(11), y1: s(23), x2: s(21), y2: s(13), color: GREEN })
    canvas.drawLine({ x1: s(11), y1: s(23), x2: s(21), y2: s(33), color: GREEN })
    return
  }
  if (maneuver === 'turn-right') {
    canvas.drawLine({ x1: s(17), y1: s(44), x2: s(17), y2: s(23), color: GREEN })
    canvas.drawLine({ x1: s(17), y1: s(23), x2: s(43), y2: s(23), color: GREEN })
    canvas.drawLine({ x1: s(43), y1: s(23), x2: s(33), y2: s(13), color: GREEN })
    canvas.drawLine({ x1: s(43), y1: s(23), x2: s(33), y2: s(33), color: GREEN })
    return
  }
  if (maneuver === 'slight-left') {
    canvas.drawLine({ x1: s(35), y1: s(44), x2: s(35), y2: s(29), color: GREEN })
    canvas.drawLine({ x1: s(35), y1: s(29), x2: s(15), y2: s(11), color: GREEN })
    canvas.drawLine({ x1: s(15), y1: s(11), x2: s(29), y2: s(11), color: GREEN })
    canvas.drawLine({ x1: s(15), y1: s(11), x2: s(15), y2: s(25), color: GREEN })
    return
  }
  if (maneuver === 'slight-right') {
    canvas.drawLine({ x1: s(19), y1: s(44), x2: s(19), y2: s(29), color: GREEN })
    canvas.drawLine({ x1: s(19), y1: s(29), x2: s(39), y2: s(11), color: GREEN })
    canvas.drawLine({ x1: s(39), y1: s(11), x2: s(25), y2: s(11), color: GREEN })
    canvas.drawLine({ x1: s(39), y1: s(11), x2: s(39), y2: s(25), color: GREEN })
    return
  }
  if (maneuver === 'sharp-left') {
    canvas.drawLine({ x1: s(37), y1: s(44), x2: s(37), y2: s(15), color: GREEN })
    canvas.drawLine({ x1: s(37), y1: s(15), x2: s(13), y2: s(37), color: GREEN })
    canvas.drawLine({ x1: s(13), y1: s(37), x2: s(13), y2: s(24), color: GREEN })
    canvas.drawLine({ x1: s(13), y1: s(37), x2: s(26), y2: s(37), color: GREEN })
    return
  }
  if (maneuver === 'sharp-right') {
    canvas.drawLine({ x1: s(17), y1: s(44), x2: s(17), y2: s(15), color: GREEN })
    canvas.drawLine({ x1: s(17), y1: s(15), x2: s(41), y2: s(37), color: GREEN })
    canvas.drawLine({ x1: s(41), y1: s(37), x2: s(41), y2: s(24), color: GREEN })
    canvas.drawLine({ x1: s(41), y1: s(37), x2: s(28), y2: s(37), color: GREEN })
    return
  }
  if (maneuver === 'uturn') {
    canvas.drawLine({ x1: s(39), y1: s(44), x2: s(39), y2: s(15), color: GREEN })
    canvas.drawLine({ x1: s(39), y1: s(15), x2: s(15), y2: s(15), color: GREEN })
    canvas.drawLine({ x1: s(15), y1: s(15), x2: s(15), y2: s(40), color: GREEN })
    canvas.drawLine({ x1: s(15), y1: s(40), x2: s(8), y2: s(31), color: GREEN })
    canvas.drawLine({ x1: s(15), y1: s(40), x2: s(23), y2: s(31), color: GREEN })
    return
  }
  if (maneuver === 'roundabout') {
    canvas.strokeCircle({ center_x: s(27), center_y: s(27), radius: s(12), color: GREEN })
    canvas.drawLine({ x1: s(27), y1: s(39), x2: s(27), y2: s(48), color: GREEN })
    canvas.drawLine({ x1: s(27), y1: s(15), x2: s(27), y2: s(6), color: GREEN })
    return
  }

  canvas.drawLine({ x1: s(27), y1: s(46), x2: s(27), y2: s(10), color: GREEN })
  canvas.drawLine({ x1: s(27), y1: s(10), x2: s(13), y2: s(24), color: GREEN })
  canvas.drawLine({ x1: s(27), y1: s(10), x2: s(41), y2: s(24), color: GREEN })
}

Page(
  BasePage({
    state: {
      pollTimer: null,
      keepAwakeTicks: 0,
      destroyed: false,
      vibrator: null,
      lastAlertKey: '',
      lastManeuver: '',
      lastSpeedSignKey: '',
      lastOverspeedVibMs: 0,
      mapSeq: 0,
      zoom: 16,
      hasRealMap: false,
      mapImgPath: '',
      widgets: {}
    },

    onInit() {
      this.state.destroyed = false
      this.keepScreenAwake()
      try {
        this.state.vibrator = new Vibrator()
      } catch (e) {}
    },

    keepScreenAwake() {
      try {
        setPageBrightTime({ brightTime: 60000 })
        pauseDropWristScreenOff({ duration: 60000 })
      } catch (e) {}
    },

    build() {
      const headerH = s(120)
      const footerH = s(110)
      const footerY = SCREEN_H - footerH
      const midY = Math.round((headerH + footerY) / 2)
      const signSz = s(56)
      const zoomSz = s(52)

      // 1. Base background
      createWidget(widget.FILL_RECT, {
        x: 0,
        y: 0,
        w: SCREEN_W,
        h: SCREEN_H,
        color: 0x0d1520
      })

      // 2. FULL-SCREEN map image (bottom Z-layer)
      this.state.widgets.mapImg = createWidget(widget.IMG, {
        x: 0,
        y: 0,
        w: SCREEN_W,
        h: SCREEN_H,
        auto_scale: true,
        src: 'map_bg.png'
      })

      // 3. Fallback vector canvas (DELETED permanently once real map loads — zero ghost lines!)
      this.state.widgets.canvas = createWidget(widget.CANVAS, {
        x: 0,
        y: 0,
        w: SCREEN_W,
        h: SCREEN_H
      })

      // 4. EDGE-TO-EDGE TOP HEADER (fits round & square bezels seamlessly)
      createWidget(widget.FILL_RECT, {
        x: 0,
        y: 0,
        w: SCREEN_W,
        h: headerH,
        color: 0x0b121c,
        alpha: 236
      })
      this.state.widgets.topDivider = createWidget(widget.FILL_RECT, {
        x: 0,
        y: headerH,
        w: SCREEN_W,
        h: 3,
        color: 0x1e344d
      })

      const arrowX = IS_SQUARE ? s(36) : s(108)
      const textX = IS_SQUARE ? s(106) : s(170)
      const textW = IS_SQUARE ? SCREEN_W - textX - s(20) : s(205)

      this.state.widgets.arrowCanvas = createWidget(widget.CANVAS, {
        x: arrowX,
        y: s(36),
        w: s(54),
        h: s(54)
      })
      drawManeuverIcon(this.state.widgets.arrowCanvas, 'idle')

      this.state.widgets.distTurn = createWidget(widget.TEXT, {
        x: textX,
        y: s(26),
        w: textW,
        h: s(46),
        color: 0xffffff,
        text_size: s(36),
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: 'Siap'
      })

      this.state.widgets.street = createWidget(widget.TEXT, {
        x: textX,
        y: s(72),
        w: textW,
        h: s(34),
        color: 0x9fb3c8,
        text_size: s(21),
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: 'Buka app Android'
      })

      // 4b. SPEED LIMIT ROAD SIGN BADGE ON LEFT SIDE OF MAP
      const signY = midY - Math.round(signSz / 2)
      this.state.widgets.speedSignCanvas = createWidget(widget.CANVAS, {
        x: s(18),
        y: signY,
        w: signSz,
        h: signSz
      })
      this.state.widgets.speedSignText = createWidget(widget.TEXT, {
        x: s(18),
        y: signY,
        w: signSz,
        h: signSz,
        color: 0x0b0f14,
        text_size: s(22),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: ''
      })

      // 5. FLOATING ZOOM + / - BUTTONS ON RIGHT SIDE OF MAP
      const zoomX = SCREEN_W - s(18) - zoomSz
      createWidget(widget.BUTTON, {
        x: zoomX,
        y: midY - zoomSz - s(6),
        w: zoomSz,
        h: zoomSz,
        radius: Math.round(zoomSz / 2),
        normal_color: 0x0b121c,
        press_color: 0x00a8ff,
        color: 0xffffff,
        text_size: s(30),
        text: '+',
        click_func: () => {
          if (this.state.zoom < 18) {
            this.state.zoom++
            this.state.widgets.status.setProperty(
              prop.TEXT,
              'Zoom ' + this.state.zoom + 'x'
            )
            this.scheduleNextPoll(100)
          }
        }
      })

      createWidget(widget.BUTTON, {
        x: zoomX,
        y: midY + s(6),
        w: zoomSz,
        h: zoomSz,
        radius: Math.round(zoomSz / 2),
        normal_color: 0x0b121c,
        press_color: 0x00a8ff,
        color: 0xffffff,
        text_size: s(30),
        text: '-',
        click_func: () => {
          if (this.state.zoom > 14) {
            this.state.zoom--
            this.state.widgets.status.setProperty(
              prop.TEXT,
              'Zoom ' + this.state.zoom + 'x'
            )
            this.scheduleNextPoll(100)
          }
        }
      })

      // 6. EDGE-TO-EDGE BOTTOM TELEMETRY FOOTER
      this.state.widgets.bottomDivider = createWidget(widget.FILL_RECT, {
        x: 0,
        y: footerY - 3,
        w: SCREEN_W,
        h: 3,
        color: 0x1e344d
      })
      createWidget(widget.FILL_RECT, {
        x: 0,
        y: footerY,
        w: SCREEN_W,
        h: footerH,
        color: 0x0b121c,
        alpha: 236
      })

      const sidePad = IS_SQUARE ? s(18) : s(84)
      const colW = Math.floor((SCREEN_W - sidePad * 2) / 3)
      const rowY = footerY + s(10)

      this.state.widgets.eta = createWidget(widget.TEXT, {
        x: sidePad,
        y: rowY,
        w: colW,
        h: s(36),
        color: 0x00e5ff,
        text_size: s(24),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '-- mnt'
      })

      this.state.widgets.totalDist = createWidget(widget.TEXT, {
        x: sidePad + colW,
        y: rowY,
        w: colW,
        h: s(36),
        color: 0xffffff,
        text_size: s(24),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '-- km'
      })

      this.state.widgets.speed = createWidget(widget.TEXT, {
        x: sidePad + colW * 2,
        y: rowY,
        w: colW,
        h: s(36),
        color: 0xffc107,
        text_size: s(24),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '0 km/j'
      })

      this.state.widgets.status = createWidget(widget.TEXT, {
        x: IS_SQUARE ? s(24) : s(110),
        y: footerY + s(50),
        w: IS_SQUARE ? SCREEN_W - s(48) : s(260),
        h: s(26),
        color: 0x829ab1,
        text_size: s(18),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: 'Menghubungkan...'
      })

      this.drawMiniMap([])
      this.scheduleNextPoll(300)
    },

    onReceivedFile(file) {
      if (!file) return
      file.on('change', (event) => {
        if (this.state.destroyed) return
        const readyState = event && event.data ? event.data.readyState : ''
        if (readyState === 'transferred' && file.filePath) {
          const params = file.params || {}
          if (params.type === 'map') {
            const newSeq = parseInt(params.seq || '0', 10) || this.state.mapSeq + 1
            this.state.mapSeq = newSeq
            this.showMapImage(file.filePath)
          }
        }
      })
    },

    showMapImage(filePath) {
      const prevPath = this.state.mapImgPath
      this.state.mapImgPath = filePath
      this.state.hasRealMap = true

      // Permanently clear and DELETE the fallback vector canvas so no ghost circle/line remains!
      if (this.state.widgets.canvas) {
        try {
          this.state.widgets.canvas.clear({ x: 0, y: 0, w: SCREEN_W, h: SCREEN_H })
          deleteWidget(this.state.widgets.canvas)
        } catch (e) {}
        this.state.widgets.canvas = null
      }

      if (this.state.widgets.mapImg) {
        this.state.widgets.mapImg.setProperty(prop.MORE, {
          x: 0,
          y: 0,
          w: SCREEN_W,
          h: SCREEN_H,
          auto_scale: true,
          src: filePath
        })
      }

      if (prevPath && prevPath !== filePath) {
        try {
          rmSync({ path: prevPath })
        } catch (e) {}
      }
    },

    scheduleNextPoll(delayMs) {
      if (this.state.destroyed) return
      if (this.state.pollTimer) {
        clearTimeout(this.state.pollTimer)
      }
      this.state.pollTimer = setTimeout(() => {
        this.fetchNav()
      }, delayMs)
    },

    fetchNav() {
      if (this.state.destroyed) return
      this.request(
        { method: 'GET_NAV', mapSeq: this.state.mapSeq, zoom: this.state.zoom },
        { timeout: 5000 }
      )
        .then((res) => {
          if (this.state.destroyed) return
          if (res && res.ok && res.data) {
            this.updateUI(res.data)
          } else {
            const msg = res && res.error ? res.error : 'Server HP mati'
            this.state.widgets.status.setProperty(prop.TEXT, msg)
          }
          this.scheduleNextPoll(1000)
        })
        .catch((err) => {
          if (this.state.destroyed) return
          const errStr =
            err && err.message
              ? err.message
              : typeof err === 'string'
                ? err
                : 'BLE timeout'
          this.state.widgets.status.setProperty(
            prop.TEXT,
            'Err: ' + String(errStr).slice(0, 24)
          )
          this.scheduleNextPoll(1500)
        })
    },

    updateUI(nav) {
      const w = this.state.widgets
      this.updateSpeedLimitUI(nav)

      if (!nav.active) {
        if (this.state.lastManeuver !== 'idle') {
          this.state.lastManeuver = 'idle'
          drawManeuverIcon(w.arrowCanvas, 'idle')
        }
        w.distTurn.setProperty(prop.TEXT, 'Siap')
        w.street.setProperty(prop.TEXT, 'Pilih tujuan di HP')
        w.eta.setProperty(prop.TEXT, '--')
        w.totalDist.setProperty(prop.TEXT, '--')
        w.speed.setProperty(prop.TEXT, (nav.speedKmh || 0) + ' km/j')
        w.status.setProperty(
          prop.TEXT,
          (nav.vehicle || 'Motor') + ' • Terhubung'
        )
        if (!this.state.hasRealMap) {
          this.drawMiniMap([])
        }
        return
      }

      this.state.keepAwakeTicks++
      if (this.state.keepAwakeTicks >= 40) {
        this.state.keepAwakeTicks = 0
        this.keepScreenAwake()
      }

      const maneuver = nav.maneuver || 'straight'
      if (this.state.lastManeuver !== maneuver) {
        this.state.lastManeuver = maneuver
        drawManeuverIcon(w.arrowCanvas, maneuver)
      }

      w.distTurn.setProperty(prop.TEXT, formatDistance(nav.distanceToTurn))
      w.street.setProperty(
        prop.TEXT,
        nav.nextStreet || nav.streetName || 'Ikuti rute'
      )
      w.eta.setProperty(prop.TEXT, formatEta(nav.etaSeconds))
      w.totalDist.setProperty(prop.TEXT, formatDistance(nav.totalDistance))
      w.speed.setProperty(
        prop.TEXT,
        Math.round(nav.speedKmh || 0) + ' km/j'
      )

      const veh = nav.vehicle || 'Nav'
      const arr = nav.arrivalTime ? 'Tiba ' + nav.arrivalTime : 'Aktif'
      w.status.setProperty(prop.TEXT, veh + ' • ' + arr)

      if (!this.state.hasRealMap) {
        this.drawMiniMap(nav.routePoints || [])
      }
      this.checkVibrationAlert(nav)
    },

    updateSpeedLimitUI(nav) {
      const w = this.state.widgets
      const limit = typeof nav.speedLimit === 'number' ? nav.speedLimit : 0
      const overspeed = Boolean(nav.overspeed && limit > 0)
      const signKey = limit + '_' + (overspeed ? '1' : '0')
      const signSz = s(56)
      const half = Math.round(signSz / 2)

      if (this.state.lastSpeedSignKey !== signKey) {
        this.state.lastSpeedSignKey = signKey
        if (w.speedSignCanvas && w.speedSignText) {
          w.speedSignCanvas.clear({ x: 0, y: 0, w: signSz, h: signSz })
          if (limit > 0) {
            w.speedSignCanvas.drawCircle({
              center_x: half,
              center_y: half,
              radius: s(26),
              color: 0xe53935
            })
            w.speedSignCanvas.drawCircle({
              center_x: half,
              center_y: half,
              radius: s(20),
              color: overspeed ? 0xffebee : 0xffffff
            })
            w.speedSignText.setProperty(prop.MORE, {
              text: String(limit),
              color: overspeed ? 0xd50000 : 0x0b0f14
            })
          } else {
            w.speedSignText.setProperty(prop.TEXT, '')
          }
        }

        const speedColor = overspeed ? 0xff3b30 : 0xffc107
        const divColor = overspeed ? 0xff3b30 : 0x1e344d
        if (w.speed) w.speed.setProperty(prop.COLOR, speedColor)
        if (w.topDivider) w.topDivider.setProperty(prop.COLOR, divColor)
        if (w.bottomDivider) w.bottomDivider.setProperty(prop.COLOR, divColor)
      }

      if (overspeed) {
        const now = Date.now()
        if (now - this.state.lastOverspeedVibMs > 15000) {
          this.state.lastOverspeedVibMs = now
          this.vibrateDouble()
        }
      }
    },

    drawMiniMap(points) {
      const canvas = this.state.widgets.canvas
      if (!canvas || this.state.hasRealMap) return

      const cx = Math.round(SCREEN_W / 2)
      const cy = Math.round(SCREEN_H * 0.58)
      const scale = (SCREEN_W / 480) * 1.4

      canvas.clear({ x: 0, y: 0, w: SCREEN_W, h: SCREEN_H })

      if (points && points.length >= 2) {
        canvas.setPaint({ color: 0x00e5ff, line_width: Math.max(5, s(8)) })
        for (let i = 0; i < points.length - 1; i++) {
          const p1 = points[i]
          const p2 = points[i + 1]
          if (!p1 || !p2 || p1.length < 2 || p2.length < 2) continue
          canvas.drawLine({
            x1: Math.round(cx + p1[0] * scale),
            y1: Math.round(cy + p1[1] * scale),
            x2: Math.round(cx + p2[0] * scale),
            y2: Math.round(cy + p2[1] * scale),
            color: 0x00e5ff
          })
        }
      }

      canvas.setPaint({ color: 0xffffff, line_width: 2 })
      canvas.drawCircle({
        center_x: cx,
        center_y: cy,
        radius: s(10),
        color: 0x00ff88
      })
      canvas.strokeCircle({
        center_x: cx,
        center_y: cy,
        radius: s(14),
        color: 0xffffff
      })
    },

    vibrateShort() {
      if (!this.state.vibrator) return
      try {
        this.state.vibrator.stop()
        this.state.vibrator.setMode(27)
        this.state.vibrator.start()
      } catch (e) {}
    },

    vibrateDouble() {
      this.vibrateShort()
      setTimeout(() => {
        if (!this.state.destroyed) {
          this.vibrateShort()
        }
      }, 320)
    },

    checkVibrationAlert(nav) {
      if (!this.state.vibrator) return
      const d = nav.distanceToTurn
      const stepKey = nav.maneuver + '_' + (nav.nextStreet || '')

      if (d <= 30 && this.state.lastAlertKey !== stepKey + '_30') {
        this.state.lastAlertKey = stepKey + '_30'
        this.vibrateShort()
      } else if (
        d > 30 &&
        d <= 100 &&
        this.state.lastAlertKey !== stepKey + '_100' &&
        this.state.lastAlertKey !== stepKey + '_30'
      ) {
        this.state.lastAlertKey = stepKey + '_100'
        this.vibrateShort()
      }
    },

    onDestroy() {
      this.state.destroyed = true
      if (this.state.pollTimer) {
        clearTimeout(this.state.pollTimer)
        this.state.pollTimer = null
      }
      if (this.state.mapImgPath) {
        try {
          rmSync({ path: this.state.mapImgPath })
        } catch (e) {}
        this.state.mapImgPath = ''
      }
      if (this.state.vibrator) {
        try {
          this.state.vibrator.stop()
        } catch (e) {}
      }
      try {
        resetPageBrightTime()
        resetDropWristScreenOff()
      } catch (e) {}
    }
  })
)

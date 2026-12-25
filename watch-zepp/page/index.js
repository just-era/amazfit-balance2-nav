import { BasePage } from '@zeppos/zml/base-page'
import { createWidget, deleteWidget, widget, align, prop } from '@zos/ui'
import { rmSync } from '@zos/fs'
import {
  setPageBrightTime,
  resetPageBrightTime,
  pauseDropWristScreenOff,
  resetDropWristScreenOff
} from '@zos/display'
import { Vibrator } from '@zos/sensor'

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
  canvas.clear({ x: 0, y: 0, w: 54, h: 54 })

  const GREEN = 0x00ff88
  const YELLOW = 0xffc107
  canvas.setPaint({ color: GREEN, line_width: 6 })

  if (maneuver === 'idle') {
    canvas.drawCircle({ center_x: 27, center_y: 27, radius: 8, color: 0x00e5ff })
    return
  }
  if (maneuver === 'arrive') {
    canvas.setPaint({ color: YELLOW, line_width: 5 })
    canvas.drawLine({ x1: 15, y1: 10, x2: 15, y2: 46, color: YELLOW })
    canvas.drawRect({ x1: 17, y1: 10, x2: 43, y2: 27, color: GREEN })
    return
  }
  if (maneuver === 'turn-left') {
    canvas.drawLine({ x1: 37, y1: 44, x2: 37, y2: 23, color: GREEN })
    canvas.drawLine({ x1: 37, y1: 23, x2: 11, y2: 23, color: GREEN })
    canvas.drawLine({ x1: 11, y1: 23, x2: 21, y2: 13, color: GREEN })
    canvas.drawLine({ x1: 11, y1: 23, x2: 21, y2: 33, color: GREEN })
    return
  }
  if (maneuver === 'turn-right') {
    canvas.drawLine({ x1: 17, y1: 44, x2: 17, y2: 23, color: GREEN })
    canvas.drawLine({ x1: 17, y1: 23, x2: 43, y2: 23, color: GREEN })
    canvas.drawLine({ x1: 43, y1: 23, x2: 33, y2: 13, color: GREEN })
    canvas.drawLine({ x1: 43, y1: 23, x2: 33, y2: 33, color: GREEN })
    return
  }
  if (maneuver === 'slight-left') {
    canvas.drawLine({ x1: 35, y1: 44, x2: 35, y2: 29, color: GREEN })
    canvas.drawLine({ x1: 35, y1: 29, x2: 15, y2: 11, color: GREEN })
    canvas.drawLine({ x1: 15, y1: 11, x2: 29, y2: 11, color: GREEN })
    canvas.drawLine({ x1: 15, y1: 11, x2: 15, y2: 25, color: GREEN })
    return
  }
  if (maneuver === 'slight-right') {
    canvas.drawLine({ x1: 19, y1: 44, x2: 19, y2: 29, color: GREEN })
    canvas.drawLine({ x1: 19, y1: 29, x2: 39, y2: 11, color: GREEN })
    canvas.drawLine({ x1: 39, y1: 11, x2: 25, y2: 11, color: GREEN })
    canvas.drawLine({ x1: 39, y1: 11, x2: 39, y2: 25, color: GREEN })
    return
  }
  if (maneuver === 'sharp-left') {
    canvas.drawLine({ x1: 37, y1: 44, x2: 37, y2: 15, color: GREEN })
    canvas.drawLine({ x1: 37, y1: 15, x2: 13, y2: 37, color: GREEN })
    canvas.drawLine({ x1: 13, y1: 37, x2: 13, y2: 24, color: GREEN })
    canvas.drawLine({ x1: 13, y1: 37, x2: 26, y2: 37, color: GREEN })
    return
  }
  if (maneuver === 'sharp-right') {
    canvas.drawLine({ x1: 17, y1: 44, x2: 17, y2: 15, color: GREEN })
    canvas.drawLine({ x1: 17, y1: 15, x2: 41, y2: 37, color: GREEN })
    canvas.drawLine({ x1: 41, y1: 37, x2: 41, y2: 24, color: GREEN })
    canvas.drawLine({ x1: 41, y1: 37, x2: 28, y2: 37, color: GREEN })
    return
  }
  if (maneuver === 'uturn') {
    canvas.drawLine({ x1: 39, y1: 44, x2: 39, y2: 15, color: GREEN })
    canvas.drawLine({ x1: 39, y1: 15, x2: 15, y2: 15, color: GREEN })
    canvas.drawLine({ x1: 15, y1: 15, x2: 15, y2: 40, color: GREEN })
    canvas.drawLine({ x1: 15, y1: 40, x2: 8, y2: 31, color: GREEN })
    canvas.drawLine({ x1: 15, y1: 40, x2: 23, y2: 31, color: GREEN })
    return
  }
  if (maneuver === 'roundabout') {
    canvas.strokeCircle({ center_x: 27, center_y: 27, radius: 12, color: GREEN })
    canvas.drawLine({ x1: 27, y1: 39, x2: 27, y2: 48, color: GREEN })
    canvas.drawLine({ x1: 27, y1: 15, x2: 27, y2: 6, color: GREEN })
    return
  }

  canvas.drawLine({ x1: 27, y1: 46, x2: 27, y2: 10, color: GREEN })
  canvas.drawLine({ x1: 27, y1: 10, x2: 13, y2: 24, color: GREEN })
  canvas.drawLine({ x1: 27, y1: 10, x2: 41, y2: 24, color: GREEN })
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
      // 1. Base background
      createWidget(widget.FILL_RECT, {
        x: 0,
        y: 0,
        w: 480,
        h: 480,
        color: 0x0d1520
      })

      // 2. FULL-SCREEN 480x480 map image (bottom Z-layer)
      this.state.widgets.mapImg = createWidget(widget.IMG, {
        x: 0,
        y: 0,
        w: 480,
        h: 480,
        auto_scale: true,
        src: 'map_bg.png'
      })

      // 3. Fallback vector canvas (DELETED permanently once real map loads — zero ghost lines!)
      this.state.widgets.canvas = createWidget(widget.CANVAS, {
        x: 0,
        y: 0,
        w: 480,
        h: 480
      })

      // 4. EDGE-TO-EDGE CURVED TOP HEADER (fits 480x480 round bezel with ZERO clipped corners)
      createWidget(widget.FILL_RECT, {
        x: 0,
        y: 0,
        w: 480,
        h: 120,
        color: 0x0b121c,
        alpha: 236
      })
      this.state.widgets.topDivider = createWidget(widget.FILL_RECT, {
        x: 0,
        y: 120,
        w: 480,
        h: 3,
        color: 0x1e344d
      })

      // Safe circular top zone: x=106..374, y=26..112
      this.state.widgets.arrowCanvas = createWidget(widget.CANVAS, {
        x: 108,
        y: 36,
        w: 54,
        h: 54
      })
      drawManeuverIcon(this.state.widgets.arrowCanvas, 'idle')

      this.state.widgets.distTurn = createWidget(widget.TEXT, {
        x: 170,
        y: 26,
        w: 205,
        h: 46,
        color: 0xffffff,
        text_size: 36,
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: 'Siap'
      })

      this.state.widgets.street = createWidget(widget.TEXT, {
        x: 170,
        y: 72,
        w: 205,
        h: 34,
        color: 0x9fb3c8,
        text_size: 21,
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: 'Buka app Android'
      })

      // 4b. SPEED LIMIT ROAD SIGN BADGE ON LEFT SIDE OF MAP (symmetrical with + / - buttons)
      this.state.widgets.speedSignCanvas = createWidget(widget.CANVAS, {
        x: 18,
        y: 214,
        w: 56,
        h: 56
      })
      this.state.widgets.speedSignText = createWidget(widget.TEXT, {
        x: 18,
        y: 214,
        w: 56,
        h: 56,
        color: 0x0b0f14,
        text_size: 22,
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: ''
      })

      // 5. FLOATING ZOOM + / - BUTTONS ON RIGHT SIDE OF MAP
      createWidget(widget.BUTTON, {
        x: 410,
        y: 184,
        w: 52,
        h: 52,
        radius: 26,
        normal_color: 0x0b121c,
        press_color: 0x00a8ff,
        color: 0xffffff,
        text_size: 30,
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
        x: 410,
        y: 248,
        w: 52,
        h: 52,
        radius: 26,
        normal_color: 0x0b121c,
        press_color: 0x00a8ff,
        color: 0xffffff,
        text_size: 30,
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

      // 6. EDGE-TO-EDGE CURVED BOTTOM TELEMETRY FOOTER (fits round bezel seamlessly)
      this.state.widgets.bottomDivider = createWidget(widget.FILL_RECT, {
        x: 0,
        y: 367,
        w: 480,
        h: 3,
        color: 0x1e344d
      })
      createWidget(widget.FILL_RECT, {
        x: 0,
        y: 370,
        w: 480,
        h: 110,
        color: 0x0b121c,
        alpha: 236
      })

      // Safe circular bottom row: x=84..396, y=378..418
      this.state.widgets.eta = createWidget(widget.TEXT, {
        x: 84,
        y: 380,
        w: 104,
        h: 36,
        color: 0x00e5ff,
        text_size: 24,
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '-- mnt'
      })

      this.state.widgets.totalDist = createWidget(widget.TEXT, {
        x: 188,
        y: 380,
        w: 104,
        h: 36,
        color: 0xffffff,
        text_size: 24,
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '-- km'
      })

      this.state.widgets.speed = createWidget(widget.TEXT, {
        x: 292,
        y: 380,
        w: 104,
        h: 36,
        color: 0xffc107,
        text_size: 24,
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '0 km/j'
      })

      // Vehicle + Arrival time / Connection status inside bottom curve (y=420..448)
      this.state.widgets.status = createWidget(widget.TEXT, {
        x: 110,
        y: 420,
        w: 260,
        h: 26,
        color: 0x829ab1,
        text_size: 18,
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
          this.state.widgets.canvas.clear({ x: 0, y: 0, w: 480, h: 480 })
          deleteWidget(this.state.widgets.canvas)
        } catch (e) {}
        this.state.widgets.canvas = null
      }

      if (this.state.widgets.mapImg) {
        this.state.widgets.mapImg.setProperty(prop.MORE, {
          x: 0,
          y: 0,
          w: 480,
          h: 480,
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

      if (this.state.lastSpeedSignKey !== signKey) {
        this.state.lastSpeedSignKey = signKey
        if (w.speedSignCanvas && w.speedSignText) {
          w.speedSignCanvas.clear({ x: 0, y: 0, w: 56, h: 56 })
          if (limit > 0) {
            w.speedSignCanvas.drawCircle({
              center_x: 28,
              center_y: 28,
              radius: 26,
              color: 0xe53935
            })
            w.speedSignCanvas.drawCircle({
              center_x: 28,
              center_y: 28,
              radius: 20,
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

      const W = 480
      const H = 480
      const cx = 240
      const cy = 278

      canvas.clear({ x: 0, y: 0, w: W, h: H })

      if (points && points.length >= 2) {
        canvas.setPaint({ color: 0x00e5ff, line_width: 8 })
        for (let i = 0; i < points.length - 1; i++) {
          const p1 = points[i]
          const p2 = points[i + 1]
          if (!p1 || !p2 || p1.length < 2 || p2.length < 2) continue
          canvas.drawLine({
            x1: Math.round(cx + p1[0] * 1.4),
            y1: Math.round(cy + p1[1] * 1.4),
            x2: Math.round(cx + p2[0] * 1.4),
            y2: Math.round(cy + p2[1] * 1.4),
            color: 0x00e5ff
          })
        }
      }

      canvas.setPaint({ color: 0xffffff, line_width: 2 })
      canvas.drawCircle({
        center_x: cx,
        center_y: cy,
        radius: 10,
        color: 0x00ff88
      })
      canvas.strokeCircle({
        center_x: cx,
        center_y: cy,
        radius: 14,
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

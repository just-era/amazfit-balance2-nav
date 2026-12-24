import { BasePage } from '@zeppos/zml/base-page'
import { createWidget, widget, align, prop } from '@zos/ui'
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
  canvas.clear({ x: 0, y: 0, w: 72, h: 72 })

  const GREEN = 0x00ff88
  const YELLOW = 0xffc107
  canvas.setPaint({ color: GREEN, line_width: 7 })

  if (maneuver === 'idle') {
    canvas.drawCircle({ center_x: 36, center_y: 36, radius: 10, color: 0x00e5ff })
    return
  }

  if (maneuver === 'arrive') {
    // Flag pole + green flag
    canvas.setPaint({ color: YELLOW, line_width: 6 })
    canvas.drawLine({ x1: 22, y1: 14, x2: 22, y2: 60, color: YELLOW })
    canvas.drawRect({ x1: 24, y1: 14, x2: 56, y2: 36, color: GREEN })
    return
  }

  if (maneuver === 'turn-left') {
    canvas.drawLine({ x1: 48, y1: 58, x2: 48, y2: 30, color: GREEN })
    canvas.drawLine({ x1: 48, y1: 30, x2: 18, y2: 30, color: GREEN })
    canvas.drawLine({ x1: 18, y1: 30, x2: 30, y2: 18, color: GREEN })
    canvas.drawLine({ x1: 18, y1: 30, x2: 30, y2: 42, color: GREEN })
    return
  }

  if (maneuver === 'turn-right') {
    canvas.drawLine({ x1: 24, y1: 58, x2: 24, y2: 30, color: GREEN })
    canvas.drawLine({ x1: 24, y1: 30, x2: 54, y2: 30, color: GREEN })
    canvas.drawLine({ x1: 54, y1: 30, x2: 42, y2: 18, color: GREEN })
    canvas.drawLine({ x1: 54, y1: 30, x2: 42, y2: 42, color: GREEN })
    return
  }

  if (maneuver === 'slight-left') {
    canvas.drawLine({ x1: 44, y1: 58, x2: 44, y2: 38, color: GREEN })
    canvas.drawLine({ x1: 44, y1: 38, x2: 22, y2: 16, color: GREEN })
    canvas.drawLine({ x1: 22, y1: 16, x2: 38, y2: 16, color: GREEN })
    canvas.drawLine({ x1: 22, y1: 16, x2: 22, y2: 32, color: GREEN })
    return
  }

  if (maneuver === 'slight-right') {
    canvas.drawLine({ x1: 28, y1: 58, x2: 28, y2: 38, color: GREEN })
    canvas.drawLine({ x1: 28, y1: 38, x2: 50, y2: 16, color: GREEN })
    canvas.drawLine({ x1: 50, y1: 16, x2: 34, y2: 16, color: GREEN })
    canvas.drawLine({ x1: 50, y1: 16, x2: 50, y2: 32, color: GREEN })
    return
  }

  if (maneuver === 'sharp-left') {
    canvas.drawLine({ x1: 48, y1: 58, x2: 48, y2: 20, color: GREEN })
    canvas.drawLine({ x1: 48, y1: 20, x2: 18, y2: 48, color: GREEN })
    canvas.drawLine({ x1: 18, y1: 48, x2: 18, y2: 32, color: GREEN })
    canvas.drawLine({ x1: 18, y1: 48, x2: 34, y2: 48, color: GREEN })
    return
  }

  if (maneuver === 'sharp-right') {
    canvas.drawLine({ x1: 24, y1: 58, x2: 24, y2: 20, color: GREEN })
    canvas.drawLine({ x1: 24, y1: 20, x2: 54, y2: 48, color: GREEN })
    canvas.drawLine({ x1: 54, y1: 48, x2: 54, y2: 32, color: GREEN })
    canvas.drawLine({ x1: 54, y1: 48, x2: 38, y2: 48, color: GREEN })
    return
  }

  if (maneuver === 'uturn') {
    canvas.drawLine({ x1: 50, y1: 58, x2: 50, y2: 22, color: GREEN })
    canvas.drawLine({ x1: 50, y1: 22, x2: 22, y2: 22, color: GREEN })
    canvas.drawLine({ x1: 22, y1: 22, x2: 22, y2: 52, color: GREEN })
    canvas.drawLine({ x1: 22, y1: 52, x2: 12, y2: 40, color: GREEN })
    canvas.drawLine({ x1: 22, y1: 52, x2: 32, y2: 40, color: GREEN })
    return
  }

  if (maneuver === 'roundabout') {
    canvas.strokeCircle({ center_x: 36, center_y: 34, radius: 16, color: GREEN })
    canvas.drawLine({ x1: 36, y1: 50, x2: 36, y2: 64, color: GREEN })
    canvas.drawLine({ x1: 36, y1: 18, x2: 36, y2: 8, color: GREEN })
    return
  }

  // Default: straight up arrow
  canvas.drawLine({ x1: 36, y1: 60, x2: 36, y2: 14, color: GREEN })
  canvas.drawLine({ x1: 36, y1: 14, x2: 20, y2: 30, color: GREEN })
  canvas.drawLine({ x1: 36, y1: 14, x2: 52, y2: 30, color: GREEN })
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
      mapSeq: 0,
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
      createWidget(widget.FILL_RECT, {
        x: 0,
        y: 0,
        w: 480,
        h: 480,
        color: 0x0b0f14
      })

      // Crisp vector maneuver arrow canvas (never renders missing-font tofu boxes!)
      this.state.widgets.arrowCanvas = createWidget(widget.CANVAS, {
        x: 78,
        y: 30,
        w: 72,
        h: 72
      })
      drawManeuverIcon(this.state.widgets.arrowCanvas, 'straight')

      this.state.widgets.distTurn = createWidget(widget.TEXT, {
        x: 164,
        y: 40,
        w: 240,
        h: 60,
        color: 0xffffff,
        text_size: 38,
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: 'Siap...'
      })

      this.state.widgets.street = createWidget(widget.TEXT, {
        x: 50,
        y: 106,
        w: 380,
        h: 34,
        color: 0x9fb3c8,
        text_size: 24,
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: 'Buka aplikasi Android di HP'
      })

      // Map box background + fallback vector canvas underneath real map IMG
      this.state.widgets.mapBg = createWidget(widget.FILL_RECT, {
        x: 80,
        y: 146,
        w: 320,
        h: 200,
        radius: 16,
        color: 0x131b24
      })

      this.state.widgets.canvas = createWidget(widget.CANVAS, {
        x: 80,
        y: 146,
        w: 320,
        h: 200
      })

      // Real OSM map IMG widget will be created lazily when first map TGA arrives
      this.state.widgets.mapImg = null

      this.state.widgets.eta = createWidget(widget.TEXT, {
        x: 60,
        y: 356,
        w: 120,
        h: 38,
        color: 0x00e5ff,
        text_size: 26,
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '-- mnt'
      })

      this.state.widgets.totalDist = createWidget(widget.TEXT, {
        x: 180,
        y: 356,
        w: 120,
        h: 38,
        color: 0xffffff,
        text_size: 26,
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '-- km'
      })

      this.state.widgets.speed = createWidget(widget.TEXT, {
        x: 300,
        y: 356,
        w: 120,
        h: 38,
        color: 0xffc107,
        text_size: 26,
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '0 km/j'
      })

      this.state.widgets.status = createWidget(widget.TEXT, {
        x: 70,
        y: 404,
        w: 340,
        h: 28,
        color: 0x627d98,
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

      if (this.state.widgets.mapImg) {
        this.state.widgets.mapImg.setProperty(prop.MORE, {
          x: 80,
          y: 146,
          w: 320,
          h: 200,
          src: filePath
        })
      } else {
        this.state.widgets.mapImg = createWidget(widget.IMG, {
          x: 80,
          y: 146,
          w: 320,
          h: 200,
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
        { method: 'GET_NAV', mapSeq: this.state.mapSeq },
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
            'Err: ' + String(errStr).slice(0, 28)
          )
          this.scheduleNextPoll(1500)
        })
    },

    updateUI(nav) {
      const w = this.state.widgets

      if (!nav.active) {
        if (this.state.lastManeuver !== 'idle') {
          this.state.lastManeuver = 'idle'
          drawManeuverIcon(w.arrowCanvas, 'idle')
        }
        w.distTurn.setProperty(prop.TEXT, 'Siap')
        w.street.setProperty(prop.TEXT, 'Pilih tujuan di aplikasi HP')
        w.eta.setProperty(prop.TEXT, '--')
        w.totalDist.setProperty(prop.TEXT, '--')
        w.speed.setProperty(prop.TEXT, (nav.speedKmh || 0) + ' km/j')
        w.status.setProperty(prop.TEXT, 'Terhubung • Menunggu rute')
        if (!this.state.widgets.mapImg) {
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
      w.status.setProperty(
        prop.TEXT,
        this.state.widgets.mapImg ? 'Peta OSM Aktif' : 'Memuat peta OSM...'
      )

      if (!this.state.widgets.mapImg) {
        this.drawMiniMap(nav.routePoints || [])
      }
      this.checkVibrationAlert(nav)
    },

    drawMiniMap(points) {
      const canvas = this.state.widgets.canvas
      if (!canvas) return

      const W = 320
      const H = 200
      const cx = W / 2
      const cy = Math.round(H * 0.68)

      canvas.clear({ x: 0, y: 0, w: W, h: H })

      canvas.setPaint({ color: 0x1f2d3d, line_width: 2 })
      canvas.strokeCircle({
        center_x: cx,
        center_y: cy,
        radius: 75,
        color: 0x1f2d3d
      })

      if (points && points.length >= 2) {
        canvas.setPaint({ color: 0x00e5ff, line_width: 6 })
        for (let i = 0; i < points.length - 1; i++) {
          const p1 = points[i]
          const p2 = points[i + 1]
          if (!p1 || !p2 || p1.length < 2 || p2.length < 2) continue
          canvas.drawLine({
            x1: Math.round(cx + p1[0]),
            y1: Math.round(cy + p1[1]),
            x2: Math.round(cx + p2[0]),
            y2: Math.round(cy + p2[1]),
            color: 0x00e5ff
          })
        }
      }

      canvas.setPaint({ color: 0xffffff, line_width: 2 })
      canvas.drawCircle({
        center_x: cx,
        center_y: cy,
        radius: 9,
        color: 0x00ff88
      })
      canvas.strokeCircle({
        center_x: cx,
        center_y: cy,
        radius: 13,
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

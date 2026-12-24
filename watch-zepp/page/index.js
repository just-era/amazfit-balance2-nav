import { BasePage } from '@zeppos/zml/base-page'
import { createWidget, widget, align, prop } from '@zos/ui'
import {
  setPageBrightTime,
  resetPageBrightTime,
  pauseDropWristScreenOff,
  resetDropWristScreenOff
} from '@zos/display'
import { Vibrator } from '@zos/sensor'

const MANEUVER_ARROWS = {
  straight: '↑',
  'turn-left': '↰',
  'turn-right': '↱',
  'sharp-left': '↙',
  'sharp-right': '↘',
  'slight-left': '↖',
  'slight-right': '↗',
  uturn: '↶',
  roundabout: '⟲',
  arrive: '⚑'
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

Page(
  BasePage({
    state: {
      pollTimer: null,
      keepAwakeTicks: 0,
      destroyed: false,
      vibrator: null,
      lastAlertKey: '',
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

      this.state.widgets.arrow = createWidget(widget.TEXT, {
        x: 70,
        y: 34,
        w: 90,
        h: 72,
        color: 0x00ff88,
        text_size: 56,
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '↑'
      })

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

      this.state.widgets.mapBg = createWidget(widget.FILL_RECT, {
        x: 80,
        y: 146,
        w: 320,
        h: 200,
        radius: 20,
        color: 0x131b24
      })

      this.state.widgets.canvas = createWidget(widget.CANVAS, {
        x: 80,
        y: 146,
        w: 320,
        h: 200
      })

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
        text: 'Menghubungkan ZML...'
      })

      this.drawMiniMap([])
      this.scheduleNextPoll(300)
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
      this.request({ method: 'GET_NAV' }, { timeout: 5000 })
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
        w.arrow.setProperty(prop.TEXT, '•')
        w.distTurn.setProperty(prop.TEXT, 'Siap')
        w.street.setProperty(prop.TEXT, 'Pilih tujuan di aplikasi HP')
        w.eta.setProperty(prop.TEXT, '--')
        w.totalDist.setProperty(prop.TEXT, '--')
        w.speed.setProperty(prop.TEXT, (nav.speedKmh || 0) + ' km/j')
        w.status.setProperty(prop.TEXT, 'Terhubung • Menunggu rute')
        this.drawMiniMap([])
        return
      }

      // Periodically refresh screen-awake timer during active navigation
      this.state.keepAwakeTicks++
      if (this.state.keepAwakeTicks >= 40) {
        this.state.keepAwakeTicks = 0
        this.keepScreenAwake()
      }

      const arrow = MANEUVER_ARROWS[nav.maneuver] || '↑'
      w.arrow.setProperty(prop.TEXT, arrow)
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
      w.status.setProperty(prop.TEXT, 'Navigasi Aktif')

      this.drawMiniMap(nav.routePoints || [])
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

      // Explicitly reset line_width so route stroke doesn't bleed into circles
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

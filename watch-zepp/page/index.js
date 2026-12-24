import { BasePage } from '@zeppos/zml/base-page'
import { createWidget, widget, align, prop } from '@zos/ui'
import { setPageBrightTime, pauseDropWristScreenOff } from '@zos/display'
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
  if (meters == null || isNaN(meters)) return '--'
  if (meters >= 1000) {
    return (meters / 1000).toFixed(1) + ' km'
  }
  return Math.round(meters) + ' m'
}

function formatEta(seconds) {
  if (seconds == null || isNaN(seconds) || seconds <= 0) return '--'
  const mins = Math.max(1, Math.round(seconds / 60))
  if (mins >= 60) {
    const h = Math.floor(mins / 60)
    const m = mins % 60
    return `${h}j ${m}m`
  }
  return `${mins} mnt`
}

Page(
  BasePage({
    state: {
      pollTimer: null,
      vibrator: null,
      lastAlertKey: '',
      widgets: {}
    },

    onInit() {
      try {
        setPageBrightTime({ brightTime: 60000 })
        pauseDropWristScreenOff({ duration: 60000 })
      } catch (e) {
        console.log('Display keep-alive not supported in this env:', e)
      }

      try {
        this.state.vibrator = new Vibrator()
      } catch (e) {
        console.log('Vibrator init error:', e)
      }
    },

    build() {
      // Background
      createWidget(widget.FILL_RECT, {
        x: 0,
        y: 0,
        w: 480,
        h: 480,
        color: 0x0b0f14
      })

      // Maneuver arrow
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

      // Distance to next turn
      this.state.widgets.distTurn = createWidget(widget.TEXT, {
        x: 160,
        y: 36,
        w: 240,
        h: 64,
        color: 0xffffff,
        text_size: 44,
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: 'Menunggu...'
      })

      // Street name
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

      // Vector Mini-Map Canvas (center 320x200)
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

      // Footer: ETA | Total Dist | Speed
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
        x: 90,
        y: 404,
        w: 300,
        h: 28,
        color: 0x627d98,
        text_size: 18,
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: 'Menghubungkan...'
      })

      this.drawMiniMap([])
      this.startPolling()
    },

    startPolling() {
      this.fetchNav()
      this.state.pollTimer = setInterval(() => {
        this.fetchNav()
      }, 1000)
    },

    fetchNav() {
      this.request({ method: 'GET_NAV' })
        .then((res) => {
          if (res && res.ok && res.data) {
            this.updateUI(res.data)
          } else {
            this.state.widgets.status.setProperty(
              prop.TEXT,
              'HP belum aktif / server mati'
            )
          }
        })
        .catch(() => {
          this.state.widgets.status.setProperty(
            prop.TEXT,
            'Menunggu koneksi Zepp BLE...'
          )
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
        w.speed.setProperty(prop.TEXT, `${nav.speedKmh || 0} km/j`)
        w.status.setProperty(prop.TEXT, 'Terhubung • Menunggu rute')
        this.drawMiniMap([])
        return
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
      w.speed.setProperty(prop.TEXT, `${Math.round(nav.speedKmh || 0)} km/j`)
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

      // Draw subtle range circle
      canvas.strokeCircle({
        center_x: cx,
        center_y: cy,
        radius: 75,
        color: 0x1f2d3d
      })

      // Draw route polyline (points are relative [dx, dy] from user position)
      if (points && points.length >= 2) {
        canvas.setPaint({ color: 0x00e5ff, line_width: 6 })
        for (let i = 0; i < points.length - 1; i++) {
          const p1 = points[i]
          const p2 = points[i + 1]
          canvas.drawLine({
            x1: Math.round(cx + p1[0]),
            y1: Math.round(cy + p1[1]),
            x2: Math.round(cx + p2[0]),
            y2: Math.round(cy + p2[1]),
            color: 0x00e5ff
          })
        }
      }

      // Draw user position marker at center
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

    checkVibrationAlert(nav) {
      if (!this.state.vibrator) return
      const d = nav.distanceToTurn
      const stepKey = `${nav.maneuver}_${nav.nextStreet || ''}`

      if (d <= 30 && this.state.lastAlertKey !== `${stepKey}_30`) {
        this.state.lastAlertKey = `${stepKey}_30`
        this.state.vibrator.stop()
        this.state.vibrator.start()
      } else if (
        d > 30 &&
        d <= 100 &&
        this.state.lastAlertKey !== `${stepKey}_100` &&
        this.state.lastAlertKey !== `${stepKey}_30`
      ) {
        this.state.lastAlertKey = `${stepKey}_100`
        this.state.vibrator.stop()
        this.state.vibrator.start()
      }
    },

    onDestroy() {
      if (this.state.pollTimer) {
        clearInterval(this.state.pollTimer)
        this.state.pollTimer = null
      }
      if (this.state.vibrator) {
        this.state.vibrator.stop()
      }
      try {
        setPageBrightTime({ brightTime: 0 })
      } catch (e) {}
    }
  })
)

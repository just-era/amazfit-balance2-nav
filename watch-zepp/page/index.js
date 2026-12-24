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
  canvas.clear({ x: 0, y: 0, w: 56, h: 56 })

  const GREEN = 0x00ff88
  const YELLOW = 0xffc107
  canvas.setPaint({ color: GREEN, line_width: 6 })

  if (maneuver === 'idle') {
    canvas.drawCircle({ center_x: 28, center_y: 28, radius: 8, color: 0x00e5ff })
    return
  }

  if (maneuver === 'arrive') {
    canvas.setPaint({ color: YELLOW, line_width: 5 })
    canvas.drawLine({ x1: 16, y1: 10, x2: 16, y2: 48, color: YELLOW })
    canvas.drawRect({ x1: 18, y1: 10, x2: 44, y2: 28, color: GREEN })
    return
  }

  if (maneuver === 'turn-left') {
    canvas.drawLine({ x1: 38, y1: 46, x2: 38, y2: 24, color: GREEN })
    canvas.drawLine({ x1: 38, y1: 24, x2: 12, y2: 24, color: GREEN })
    canvas.drawLine({ x1: 12, y1: 24, x2: 22, y2: 14, color: GREEN })
    canvas.drawLine({ x1: 12, y1: 24, x2: 22, y2: 34, color: GREEN })
    return
  }

  if (maneuver === 'turn-right') {
    canvas.drawLine({ x1: 18, y1: 46, x2: 18, y2: 24, color: GREEN })
    canvas.drawLine({ x1: 18, y1: 24, x2: 44, y2: 24, color: GREEN })
    canvas.drawLine({ x1: 44, y1: 24, x2: 34, y2: 14, color: GREEN })
    canvas.drawLine({ x1: 44, y1: 24, x2: 34, y2: 34, color: GREEN })
    return
  }

  if (maneuver === 'slight-left') {
    canvas.drawLine({ x1: 36, y1: 46, x2: 36, y2: 30, color: GREEN })
    canvas.drawLine({ x1: 36, y1: 30, x2: 16, y2: 12, color: GREEN })
    canvas.drawLine({ x1: 16, y1: 12, x2: 30, y2: 12, color: GREEN })
    canvas.drawLine({ x1: 16, y1: 12, x2: 16, y2: 26, color: GREEN })
    return
  }

  if (maneuver === 'slight-right') {
    canvas.drawLine({ x1: 20, y1: 46, x2: 20, y2: 30, color: GREEN })
    canvas.drawLine({ x1: 20, y1: 30, x2: 40, y2: 12, color: GREEN })
    canvas.drawLine({ x1: 40, y1: 12, x2: 26, y2: 12, color: GREEN })
    canvas.drawLine({ x1: 40, y1: 12, x2: 40, y2: 26, color: GREEN })
    return
  }

  if (maneuver === 'sharp-left') {
    canvas.drawLine({ x1: 38, y1: 46, x2: 38, y2: 16, color: GREEN })
    canvas.drawLine({ x1: 38, y1: 16, x2: 14, y2: 38, color: GREEN })
    canvas.drawLine({ x1: 14, y1: 38, x2: 14, y2: 25, color: GREEN })
    canvas.drawLine({ x1: 14, y1: 38, x2: 27, y2: 38, color: GREEN })
    return
  }

  if (maneuver === 'sharp-right') {
    canvas.drawLine({ x1: 18, y1: 46, x2: 18, y2: 16, color: GREEN })
    canvas.drawLine({ x1: 18, y1: 16, x2: 42, y2: 38, color: GREEN })
    canvas.drawLine({ x1: 42, y1: 38, x2: 42, y2: 25, color: GREEN })
    canvas.drawLine({ x1: 42, y1: 38, x2: 29, y2: 38, color: GREEN })
    return
  }

  if (maneuver === 'uturn') {
    canvas.drawLine({ x1: 40, y1: 46, x2: 40, y2: 16, color: GREEN })
    canvas.drawLine({ x1: 40, y1: 16, x2: 16, y2: 16, color: GREEN })
    canvas.drawLine({ x1: 16, y1: 16, x2: 16, y2: 42, color: GREEN })
    canvas.drawLine({ x1: 16, y1: 42, x2: 8, y2: 32, color: GREEN })
    canvas.drawLine({ x1: 16, y1: 42, x2: 24, y2: 32, color: GREEN })
    return
  }

  if (maneuver === 'roundabout') {
    canvas.strokeCircle({ center_x: 28, center_y: 28, radius: 13, color: GREEN })
    canvas.drawLine({ x1: 28, y1: 41, x2: 28, y2: 50, color: GREEN })
    canvas.drawLine({ x1: 28, y1: 15, x2: 28, y2: 6, color: GREEN })
    return
  }

  // Straight up
  canvas.drawLine({ x1: 28, y1: 48, x2: 28, y2: 10, color: GREEN })
  canvas.drawLine({ x1: 28, y1: 10, x2: 14, y2: 24, color: GREEN })
  canvas.drawLine({ x1: 28, y1: 10, x2: 42, y2: 24, color: GREEN })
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
        color: 0x131b24
      })

      // 2. FULL-SCREEN 480x480 OSM map image (created FIRST so HUD pills always float on top!)
      this.state.widgets.mapImg = createWidget(widget.IMG, {
        x: 0,
        y: 0,
        w: 480,
        h: 480,
        auto_scale: true,
        src: 'map_bg.png'
      })

      // 3. Fallback full-screen vector mini-map canvas (hidden once real OSM map loads)
      this.state.widgets.canvas = createWidget(widget.CANVAS, {
        x: 0,
        y: 0,
        w: 480,
        h: 480
      })

      // 4. Floating TOP navigation HUD card (overlaid cleanly on top of full-screen map)
      createWidget(widget.FILL_RECT, {
        x: 74,
        y: 22,
        w: 332,
        h: 98,
        radius: 26,
        color: 0x0b0f14,
        alpha: 220
      })

      this.state.widgets.arrowCanvas = createWidget(widget.CANVAS, {
        x: 94,
        y: 42,
        w: 56,
        h: 56
      })
      drawManeuverIcon(this.state.widgets.arrowCanvas, 'straight')

      this.state.widgets.distTurn = createWidget(widget.TEXT, {
        x: 160,
        y: 28,
        w: 230,
        h: 46,
        color: 0xffffff,
        text_size: 36,
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: 'Siap...'
      })

      this.state.widgets.street = createWidget(widget.TEXT, {
        x: 160,
        y: 74,
        w: 230,
        h: 34,
        color: 0x9fb3c8,
        text_size: 22,
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: 'Buka app Android'
      })

      // 5. Floating BOTTOM telemetry HUD card (ETA | Total Dist | Speed)
      createWidget(widget.FILL_RECT, {
        x: 70,
        y: 374,
        w: 340,
        h: 64,
        radius: 26,
        color: 0x0b0f14,
        alpha: 220
      })

      this.state.widgets.eta = createWidget(widget.TEXT, {
        x: 76,
        y: 386,
        w: 108,
        h: 38,
        color: 0x00e5ff,
        text_size: 24,
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '-- mnt'
      })

      this.state.widgets.totalDist = createWidget(widget.TEXT, {
        x: 186,
        y: 386,
        w: 108,
        h: 38,
        color: 0xffffff,
        text_size: 24,
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '-- km'
      })

      this.state.widgets.speed = createWidget(widget.TEXT, {
        x: 296,
        y: 386,
        w: 108,
        h: 38,
        color: 0xffc107,
        text_size: 24,
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '0 km/j'
      })

      this.state.widgets.status = createWidget(widget.TEXT, {
        x: 110,
        y: 440,
        w: 260,
        h: 24,
        color: 0x9fb3c8,
        text_size: 16,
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

      if (this.state.widgets.canvas) {
        this.state.widgets.canvas.setProperty(prop.VISIBLE, false)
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
            'Err: ' + String(errStr).slice(0, 26)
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
        w.street.setProperty(prop.TEXT, 'Pilih tujuan di HP')
        w.eta.setProperty(prop.TEXT, '--')
        w.totalDist.setProperty(prop.TEXT, '--')
        w.speed.setProperty(prop.TEXT, (nav.speedKmh || 0) + ' km/j')
        w.status.setProperty(prop.TEXT, 'Terhubung')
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
      w.status.setProperty(
        prop.TEXT,
        this.state.hasRealMap ? 'OSM Live' : 'Memuat peta...'
      )

      if (!this.state.hasRealMap) {
        this.drawMiniMap(nav.routePoints || [])
      }
      this.checkVibrationAlert(nav)
    },

    drawMiniMap(points) {
      const canvas = this.state.widgets.canvas
      if (!canvas) return

      const W = 480
      const H = 480
      const cx = 240
      const cy = 288

      canvas.clear({ x: 0, y: 0, w: W, h: H })

      canvas.setPaint({ color: 0x1f2d3d, line_width: 2 })
      canvas.strokeCircle({
        center_x: cx,
        center_y: cy,
        radius: 110,
        color: 0x1f2d3d
      })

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

import { createWidget, widget, align, prop } from '@zos/ui'
import { createConnect, send, disConnect, connectStatus } from '@zos/ble'
import { setPageBrightTime, pauseDropWristScreenOff } from '@zos/display'
import { Vibrator } from '@zos/sensor'

var MANEUVER_ARROWS = {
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
  var mins = Math.max(1, Math.round(seconds / 60))
  if (mins >= 60) {
    var h = Math.floor(mins / 60)
    var m = mins % 60
    return h + 'j ' + m + 'm'
  }
  return mins + ' mnt'
}

function bytesToStr(buf, size) {
  var view = new Uint8Array(buf, 0, size || buf.byteLength)
  var out = ''
  var i = 0
  while (i < view.length) {
    var c = view[i++]
    if (c < 0x80) {
      out += String.fromCharCode(c)
    } else if (c < 0xe0 && i < view.length) {
      out += String.fromCharCode(((c & 0x1f) << 6) | (view[i++] & 0x3f))
    } else if (i + 1 < view.length) {
      out += String.fromCharCode(
        ((c & 0x0f) << 12) | ((view[i++] & 0x3f) << 6) | (view[i++] & 0x3f)
      )
    }
  }
  return out
}

Page({
  state: {
    pollTimer: null,
    vibrator: null,
    lastAlertKey: '',
    pingCount: 0,
    widgets: {}
  },

  onInit() {
    try {
      setPageBrightTime({ brightTime: 60000 })
      pauseDropWristScreenOff({ duration: 60000 })
    } catch (e) {}

    try {
      this.state.vibrator = new Vibrator()
    } catch (e) {}
  },

  build() {
    var self = this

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

    createConnect(function (index, data, size) {
      try {
        var jsonStr = bytesToStr(data, size)
        var nav = JSON.parse(jsonStr)
        if (nav.error) {
          self.state.widgets.status.setProperty(prop.TEXT, nav.error)
        } else {
          self.updateUI(nav)
        }
      } catch (e) {
        self.state.widgets.status.setProperty(prop.TEXT, 'Data error')
      }
    })

    this.startPolling()
  },

  startPolling() {
    var self = this
    var pingBuf = new Uint8Array([1]).buffer

    this.state.pollTimer = setInterval(function () {
      self.state.pingCount++
      if (connectStatus()) {
        send(pingBuf, 1)
        if (self.state.pingCount % 3 === 1) {
          self.state.widgets.status.setProperty(
            prop.TEXT,
            'BLE OK • Menunggu balasan HP'
          )
        }
      } else {
        self.state.widgets.status.setProperty(
          prop.TEXT,
          'Zepp BLE terputus'
        )
      }
    }, 1000)
  },

  updateUI(nav) {
    var w = this.state.widgets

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

    var arrow = MANEUVER_ARROWS[nav.maneuver] || '↑'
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
    var canvas = this.state.widgets.canvas
    if (!canvas) return

    var W = 320
    var H = 200
    var cx = W / 2
    var cy = Math.round(H * 0.68)

    canvas.clear({ x: 0, y: 0, w: W, h: H })

    canvas.strokeCircle({
      center_x: cx,
      center_y: cy,
      radius: 75,
      color: 0x1f2d3d
    })

    if (points && points.length >= 2) {
      canvas.setPaint({ color: 0x00e5ff, line_width: 6 })
      for (var i = 0; i < points.length - 1; i++) {
        var p1 = points[i]
        var p2 = points[i + 1]
        canvas.drawLine({
          x1: Math.round(cx + p1[0]),
          y1: Math.round(cy + p1[1]),
          x2: Math.round(cx + p2[0]),
          y2: Math.round(cy + p2[1]),
          color: 0x00e5ff
        })
      }
    }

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
    var d = nav.distanceToTurn
    var stepKey = nav.maneuver + '_' + (nav.nextStreet || '')

    if (d <= 30 && this.state.lastAlertKey !== stepKey + '_30') {
      this.state.lastAlertKey = stepKey + '_30'
      this.state.vibrator.stop()
      this.state.vibrator.start()
    } else if (
      d > 30 &&
      d <= 100 &&
      this.state.lastAlertKey !== stepKey + '_100' &&
      this.state.lastAlertKey !== stepKey + '_30'
    ) {
      this.state.lastAlertKey = stepKey + '_100'
      this.state.vibrator.stop()
      this.state.vibrator.start()
    }
  },

  onDestroy() {
    if (this.state.pollTimer) {
      clearInterval(this.state.pollTimer)
      this.state.pollTimer = null
    }
    try {
      disConnect()
    } catch (e) {}
    if (this.state.vibrator) {
      this.state.vibrator.stop()
    }
    try {
      setPageBrightTime({ brightTime: 0 })
    } catch (e) {}
  }
})

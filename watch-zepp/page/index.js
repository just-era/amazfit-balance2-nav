import { BasePage } from '@zeppos/zml/base-page'
import { createWidget, deleteWidget, widget, align, prop, event, setStatusBarVisible } from '@zos/ui'
import { rmSync } from '@zos/fs'
import { getDeviceInfo } from '@zos/device'
import {
  setPageBrightTime,
  resetPageBrightTime,
  pauseDropWristScreenOff,
  resetDropWristScreenOff,
  setWakeUpRelaunch
} from '@zos/display'
import { Vibrator, HeartRate } from '@zos/sensor'

let SCREEN_W = 480
let SCREEN_H = 480
let IS_SQUARE = false
try {
  const info = getDeviceInfo()
  if (info && info.width > 0) SCREEN_W = info.width
  if (info && info.height > 0) SCREEN_H = info.height
  IS_SQUARE = (info && info.screenShape === 0) || SCREEN_W !== SCREEN_H
} catch (e) {
  IS_SQUARE = SCREEN_W !== SCREEN_H
}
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

function gradeColorHex(gradeCode) {
  if (gradeCode >= 4) return 0xff453a // Very steep (>11%) - Red
  if (gradeCode === 3) return 0xff9f0a // Steep (6-11%) - Orange
  if (gradeCode === 2) return 0xffd60a // Moderate (2-6%) - Yellow
  return 0x30d158 // Easy / Descent - Green
}

function drawManeuverIcon(canvas, maneuver, isTrail) {
  if (!canvas) return
  const sz = s(52)
  canvas.clear({ x: 0, y: 0, w: sz, h: sz })

  const COLOR = isTrail ? 0xffffff : 0x00ff88
  const YELLOW = 0xffc107
  canvas.setPaint({ color: COLOR, line_width: Math.max(4, s(6)) })

  if (maneuver === 'idle') {
    canvas.drawCircle({ center_x: s(26), center_y: s(26), radius: s(8), color: 0x00e5ff })
    return
  }
  if (maneuver === 'arrive') {
    canvas.setPaint({ color: YELLOW, line_width: Math.max(3, s(5)) })
    canvas.drawLine({ x1: s(15), y1: s(10), x2: s(15), y2: s(44), color: YELLOW })
    canvas.drawRect({ x1: s(17), y1: s(10), x2: s(41), y2: s(26), color: 0x00ff88 })
    return
  }
  if (maneuver === 'turn-left') {
    canvas.drawLine({ x1: s(35), y1: s(42), x2: s(35), y2: s(22), color: COLOR })
    canvas.drawLine({ x1: s(35), y1: s(22), x2: s(11), y2: s(22), color: COLOR })
    canvas.drawLine({ x1: s(11), y1: s(22), x2: s(20), y2: s(13), color: COLOR })
    canvas.drawLine({ x1: s(11), y1: s(22), x2: s(20), y2: s(31), color: COLOR })
    return
  }
  if (maneuver === 'turn-right') {
    canvas.drawLine({ x1: s(17), y1: s(42), x2: s(17), y2: s(22), color: COLOR })
    canvas.drawLine({ x1: s(17), y1: s(22), x2: s(41), y2: s(22), color: COLOR })
    canvas.drawLine({ x1: s(41), y1: s(22), x2: s(32), y2: s(13), color: COLOR })
    canvas.drawLine({ x1: s(41), y1: s(22), x2: s(32), y2: s(31), color: COLOR })
    return
  }
  if (maneuver === 'slight-left') {
    canvas.drawLine({ x1: s(34), y1: s(42), x2: s(34), y2: s(28), color: COLOR })
    canvas.drawLine({ x1: s(34), y1: s(28), x2: s(15), y2: s(11), color: COLOR })
    canvas.drawLine({ x1: s(15), y1: s(11), x2: s(28), y2: s(11), color: COLOR })
    canvas.drawLine({ x1: s(15), y1: s(11), x2: s(15), y2: s(24), color: COLOR })
    return
  }
  if (maneuver === 'slight-right') {
    canvas.drawLine({ x1: s(18), y1: s(42), x2: s(18), y2: s(28), color: COLOR })
    canvas.drawLine({ x1: s(18), y1: s(28), x2: s(37), y2: s(11), color: COLOR })
    canvas.drawLine({ x1: s(37), y1: s(11), x2: s(24), y2: s(11), color: COLOR })
    canvas.drawLine({ x1: s(37), y1: s(11), x2: s(37), y2: s(24), color: COLOR })
    return
  }
  if (maneuver === 'sharp-left') {
    canvas.drawLine({ x1: s(35), y1: s(42), x2: s(35), y2: s(14), color: COLOR })
    canvas.drawLine({ x1: s(35), y1: s(14), x2: s(13), y2: s(35), color: COLOR })
    canvas.drawLine({ x1: s(13), y1: s(35), x2: s(13), y2: s(23), color: COLOR })
    canvas.drawLine({ x1: s(13), y1: s(35), x2: s(25), y2: s(35), color: COLOR })
    return
  }
  if (maneuver === 'sharp-right') {
    canvas.drawLine({ x1: s(17), y1: s(42), x2: s(17), y2: s(14), color: COLOR })
    canvas.drawLine({ x1: s(17), y1: s(14), x2: s(39), y2: s(35), color: COLOR })
    canvas.drawLine({ x1: s(39), y1: s(35), x2: s(39), y2: s(23), color: COLOR })
    canvas.drawLine({ x1: s(39), y1: s(35), x2: s(27), y2: s(35), color: COLOR })
    return
  }
  if (maneuver === 'uturn') {
    canvas.drawLine({ x1: s(37), y1: s(42), x2: s(37), y2: s(14), color: COLOR })
    canvas.drawLine({ x1: s(37), y1: s(14), x2: s(15), y2: s(14), color: COLOR })
    canvas.drawLine({ x1: s(15), y1: s(14), x2: s(15), y2: s(38), color: COLOR })
    canvas.drawLine({ x1: s(15), y1: s(38), x2: s(8), y2: s(30), color: COLOR })
    canvas.drawLine({ x1: s(15), y1: s(38), x2: s(22), y2: s(30), color: COLOR })
    return
  }
  if (maneuver === 'roundabout') {
    canvas.strokeCircle({ center_x: s(26), center_y: s(26), radius: s(11), color: COLOR })
    canvas.drawLine({ x1: s(26), y1: s(37), x2: s(26), y2: s(46), color: COLOR })
    canvas.drawLine({ x1: s(26), y1: s(15), x2: s(26), y2: s(6), color: COLOR })
    return
  }

  canvas.drawLine({ x1: s(26), y1: s(44), x2: s(26), y2: s(10), color: COLOR })
  canvas.drawLine({ x1: s(26), y1: s(10), x2: s(13), y2: s(23), color: COLOR })
  canvas.drawLine({ x1: s(26), y1: s(10), x2: s(39), y2: s(23), color: COLOR })
}

function drawCompassNeedle(canvas, headingDeg, locked) {
  if (!canvas) return
  const sz = s(44)
  const cx = Math.round(sz / 2)
  const cy = Math.round(sz / 2)
  canvas.clear({ x: 0, y: 0, w: sz, h: sz })
  canvas.drawCircle({ center_x: cx, center_y: cy, radius: s(20), color: 0x0b121c })
  const ringColor = locked ? 0xffd60a : 0x486581
  canvas.setPaint({ color: ringColor, line_width: locked ? 3 : 2 })
  canvas.strokeCircle({ center_x: cx, center_y: cy, radius: s(19), color: ringColor })

  // When locked North-Up, needle always points straight up (0°); otherwise points to -headingDeg
  const effDeg = locked ? 0 : -headingDeg
  const rad = ((effDeg - 90) * Math.PI) / 180
  const r = s(13)
  const nx = Math.round(cx + Math.cos(rad) * r)
  const ny = Math.round(cy + Math.sin(rad) * r)
  const sx = Math.round(cx - Math.cos(rad) * r)
  const sy = Math.round(cy - Math.sin(rad) * r)

  canvas.setPaint({ color: 0xff3b30, line_width: Math.max(3, s(4)) })
  canvas.drawLine({ x1: cx, y1: cy, x2: nx, y2: ny, color: 0xff3b30 })
  canvas.setPaint({ color: 0x9fb3c8, line_width: Math.max(2, s(3)) })
  canvas.drawLine({ x1: cx, y1: cy, x2: sx, y2: sy, color: 0x9fb3c8 })
  canvas.drawCircle({ center_x: cx, center_y: cy, radius: s(3), color: locked ? 0xffd60a : 0xffffff })
}

function drawElevationGraph(canvas, bins, w, h) {
  if (!canvas) return
  canvas.clear({ x: 0, y: 0, w: w, h: h })
  if (!bins || bins.length < 4) return

  const count = Math.floor(bins.length / 2)
  const padX = s(12)
  const usableW = Math.max(20, w - padX * 2)
  const colW = Math.max(2, Math.floor(usableW / count))
  const maxBarH = Math.max(s(8), Math.round(h * 0.36))

  for (let i = 0; i < count; i++) {
    const hPct = Math.max(12, Math.min(100, bins[i * 2] || 15))
    const grade = bins[i * 2 + 1] || 1
    const barH = Math.max(3, Math.round((hPct / 100) * maxBarH))
    const x1 = padX + i * colW
    const y1 = h - barH
    canvas.drawRect({
      x1: x1,
      y1: y1,
      x2: x1 + colW,
      y2: h,
      color: gradeColorHex(grade)
    })
  }

  // White current-position pin on the left edge of the profile
  const firstPct = Math.max(12, Math.min(100, bins[0] || 20))
  const pinTopY = Math.max(h - maxBarH - s(4), h - Math.round((firstPct / 100) * maxBarH) - s(6))
  canvas.setPaint({ color: 0xffffff, line_width: Math.max(2, s(2)) })
  canvas.drawLine({ x1: padX + s(2), y1: pinTopY, x2: padX + s(2), y2: h, color: 0xffffff })
  canvas.drawCircle({ center_x: padX + s(2), center_y: pinTopY, radius: s(4), color: 0xffffff })
}

Page(
  BasePage({
    state: {
      pollTimer: null,
      keepAwakeTicks: 0,
      destroyed: false,
      vibrator: null,
      hrSensor: null,
      heartRate: 0,
      showPaceInsteadOfHr: false,
      preferRoadFooter: false,
      lastAlertKey: '',
      lastManeuver: '',
      lastSpeedSignKey: '',
      lastHeadingBucket: -999,
      northUpLocked: false,
      pendingNorthUp: -1,
      lastElevKey: '',
      lastOverspeedVibMs: 0,
      lastWakeActionMs: Date.now(),
      isScreenSleeping: false,
      autoScreenOff: true,
      mapSeq: 0,
      zoom: 16,
      hasRealMap: false,
      mapImgPath: '',
      widgets: {}
    },

    onInit() {
      this.state.destroyed = false
      this.state.lastWakeActionMs = Date.now()
      try {
        if (typeof setStatusBarVisible === 'function') {
          setStatusBarVisible(false)
        }
      } catch (e) {}
      this.keepScreenAwake(20000)
      try {
        setWakeUpRelaunch({ relaunch: true })
      } catch (e) {}
      try {
        this.state.vibrator = new Vibrator()
      } catch (e) {}
      try {
        const hr = new HeartRate()
        this.state.hrSensor = hr
        const cur = hr.getCurrent()
        if (cur && cur > 0) this.state.heartRate = cur
        this.state.hrCallback = () => {
          try {
            const val = hr.getCurrent()
            if (val && val > 0) {
              this.state.heartRate = val
            }
          } catch (e) {}
        }
        hr.onCurrentChange(this.state.hrCallback)
      } catch (e) {}
    },

    keepScreenAwake(ms) {
      const dur = ms || 60000
      try {
        setPageBrightTime({ brightTime: dur })
        pauseDropWristScreenOff({ duration: dur })
      } catch (e) {}
    },

    allowScreenOff() {
      try {
        resetPageBrightTime()
        resetDropWristScreenOff()
      } catch (e) {}
    },

    setSleepCurtain(sleeping) {
      if (this.state.isScreenSleeping === sleeping) return
      this.state.isScreenSleeping = sleeping
      const w = this.state.widgets
      if (w.sleepOverlay) {
        w.sleepOverlay.setProperty(prop.VISIBLE, sleeping)
      }
      if (w.sleepText) {
        w.sleepText.setProperty(prop.VISIBLE, sleeping)
      }
      if (sleeping) {
        this.allowScreenOff()
      } else {
        this.state.lastWakeActionMs = Date.now()
        this.keepScreenAwake(18000)
      }
    },

    build() {
      try {
        if (typeof setStatusBarVisible === 'function') {
          setStatusBarVisible(false)
        }
      } catch (e) {}
      const midY = Math.round(SCREEN_H / 2)
      const signSz = s(52)
      const zoomSz = s(44)

      // 1. Base background
      createWidget(widget.FILL_RECT, {
        x: 0,
        y: 0,
        w: SCREEN_W,
        h: SCREEN_H,
        color: 0x05080d
      })

      // 2. FULL-SCREEN map image (bottom Z-layer — edge-to-edge Opsi B)
      this.state.widgets.mapImg = createWidget(widget.IMG, {
        x: 0,
        y: 0,
        w: SCREEN_W,
        h: SCREEN_H,
        auto_scale: true,
        src: 'map_bg.png'
      })

      // 3. Fallback vector canvas (DELETED once real map loads)
      this.state.widgets.canvas = createWidget(widget.CANVAS, {
        x: 0,
        y: 0,
        w: SCREEN_W,
        h: SCREEN_H
      })

      // 4. TOP FLOATING TRANSLUCENT GLASS PILL (Next turn + distance + orange progress bar)
      const topPillW = IS_SQUARE ? SCREEN_W - s(44) : s(252)
      const topPillH = s(88)
      const topPillX = Math.round((SCREEN_W - topPillW) / 2)
      const topPillY = IS_SQUARE ? s(18) : s(26)
      const topRadius = IS_SQUARE ? s(26) : s(30)

      createWidget(widget.FILL_RECT, {
        x: topPillX,
        y: topPillY,
        w: topPillW,
        h: topPillH,
        radius: topRadius,
        color: 0x0a1322,
        alpha: 175
      })
      this.state.widgets.topDivider = createWidget(widget.STROKE_RECT, {
        x: topPillX,
        y: topPillY,
        w: topPillW,
        h: topPillH,
        radius: topRadius,
        line_width: 2,
        color: 0x38506e
      })

      const arrowX = topPillX + s(16)
      const textX = topPillX + s(70)
      const textW = topPillW - s(82)

      this.state.widgets.arrowCanvas = createWidget(widget.CANVAS, {
        x: arrowX,
        y: topPillY + s(12),
        w: s(50),
        h: s(50)
      })
      drawManeuverIcon(this.state.widgets.arrowCanvas, 'idle', false)

      this.state.widgets.distTurn = createWidget(widget.TEXT, {
        x: textX,
        y: topPillY + s(8),
        w: textW,
        h: s(38),
        color: 0xffffff,
        text_size: s(32),
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: 'Siap'
      })

      this.state.widgets.street = createWidget(widget.TEXT, {
        x: textX,
        y: topPillY + s(44),
        w: textW,
        h: s(24),
        color: 0xcbd5e1,
        text_size: s(18),
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: 'Buka app Android'
      })

      // Orange-gold turn progress bar tucked neatly inside bottom of top glass pill
      const barW = topPillW - s(56)
      const barX = topPillX + s(28)
      const barY = topPillY + topPillH - s(13)
      this.state.widgets.turnBarBg = createWidget(widget.FILL_RECT, {
        x: barX,
        y: barY,
        w: barW,
        h: s(6),
        radius: s(3),
        color: 0x243b53
      })
      this.state.widgets.turnBarFill = createWidget(widget.FILL_RECT, {
        x: barX,
        y: barY,
        w: s(12),
        h: s(6),
        radius: s(3),
        color: 0xff9100
      })
      this.state.turnBarMaxW = barW

      // 4b. MID-LEFT FLOATING GLASS PILL: HR/Pace (Trail HUD) OR Speed Limit Sign (Road)
      const leftX = IS_SQUARE ? s(10) : s(16)
      const hrPillW = s(104)
      const hrPillH = s(42)
      const hrPillY = midY - Math.round(hrPillH / 2)

      this.state.widgets.hrPillBg = createWidget(widget.FILL_RECT, {
        x: leftX,
        y: hrPillY,
        w: hrPillW,
        h: hrPillH,
        radius: Math.round(hrPillH / 2),
        color: 0x0a1322,
        alpha: 175
      })
      this.state.widgets.hrPillBorder = createWidget(widget.STROKE_RECT, {
        x: leftX,
        y: hrPillY,
        w: hrPillW,
        h: hrPillH,
        radius: Math.round(hrPillH / 2),
        line_width: 2,
        color: 0x38506e
      })
      this.state.widgets.hrPillBg.setProperty(prop.VISIBLE, false)
      this.state.widgets.hrPillBorder.setProperty(prop.VISIBLE, false)

      this.state.widgets.hrPaceText = createWidget(widget.TEXT, {
        x: leftX,
        y: hrPillY,
        w: hrPillW,
        h: hrPillH,
        color: 0xff5252,
        text_size: s(21),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: ''
      })
      this.state.widgets.hrPaceText.addEventListener(event.CLICK_UP, () => {
        this.state.showPaceInsteadOfHr = !this.state.showPaceInsteadOfHr
        this.state.lastWakeActionMs = Date.now()
      })

      // Compact Waypoint Glass Pill (shown only when hiking/touring next waypoint exists)
      const wpPillY = hrPillY + hrPillH + s(8)
      const wpPillW = s(126)
      const wpPillH = s(68)
      this.state.widgets.wpPillBg = createWidget(widget.FILL_RECT, {
        x: leftX,
        y: wpPillY,
        w: wpPillW,
        h: wpPillH,
        radius: s(16),
        color: 0x0a1322,
        alpha: 175
      })
      this.state.widgets.wpPillBg.setProperty(prop.VISIBLE, false)

      this.state.widgets.wpName = createWidget(widget.TEXT, {
        x: leftX + s(8),
        y: wpPillY + s(4),
        w: wpPillW - s(16),
        h: s(22),
        color: 0xffffff,
        text_size: s(18),
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: ''
      })
      this.state.widgets.wpDist = createWidget(widget.TEXT, {
        x: leftX + s(8),
        y: wpPillY + s(25),
        w: wpPillW - s(16),
        h: s(20),
        color: 0xe2e8f0,
        text_size: s(17),
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: ''
      })
      this.state.widgets.wpClimb = createWidget(widget.TEXT, {
        x: leftX + s(8),
        y: wpPillY + s(44),
        w: wpPillW - s(16),
        h: s(20),
        color: 0x00ff88,
        text_size: s(17),
        align_h: align.LEFT,
        align_v: align.CENTER_V,
        text: ''
      })

      // Speed limit sign (shown during road driving)
      const signY = midY - Math.round(signSz / 2)
      this.state.widgets.speedSignCanvas = createWidget(widget.CANVAS, {
        x: leftX,
        y: signY,
        w: signSz,
        h: signSz
      })
      this.state.widgets.speedSignText = createWidget(widget.TEXT, {
        x: leftX,
        y: signY,
        w: signSz,
        h: signSz,
        color: 0x0b0f14,
        text_size: s(21),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: ''
      })

      // 5. RIGHT SIDE: Mini Compass (top-right safe zone) + Translucent Zoom +/- (mid-right)
      this.state.widgets.compassCanvas = createWidget(widget.CANVAS, {
        x: SCREEN_W - (IS_SQUARE ? s(58) : s(110)),
        y: IS_SQUARE ? topPillY + topPillH + s(10) : s(114),
        w: s(44),
        h: s(44)
      })
      drawCompassNeedle(this.state.widgets.compassCanvas, 0, false)
      this.state.widgets.compassCanvas.addEventListener(event.CLICK_UP, () => {
        this.state.lastWakeActionMs = Date.now()
        this.state.northUpLocked = !this.state.northUpLocked
        this.state.pendingNorthUp = this.state.northUpLocked ? 1 : 0
        this.state.lastHeadingBucket = -999
        drawCompassNeedle(this.state.widgets.compassCanvas, 0, this.state.northUpLocked)
        this.vibrateShort()
        if (this.state.widgets.status) {
          this.state.widgets.status.setProperty(
            prop.TEXT,
            this.state.northUpLocked ? 'Kunci Utara' : 'Kompas Aktif'
          )
        }
        this.scheduleNextPoll(100)
      })

      // Compact Zoom + / - buttons at mid-right safe zone
      const zoomX = SCREEN_W - (IS_SQUARE ? s(12) : s(18)) - zoomSz
      createWidget(widget.BUTTON, {
        x: zoomX,
        y: midY - zoomSz - s(4),
        w: zoomSz,
        h: zoomSz,
        radius: Math.round(zoomSz / 2),
        normal_color: 0x0a1322,
        press_color: 0x00a8ff,
        color: 0xffffff,
        text_size: s(24),
        text: '+',
        click_func: () => {
          this.state.lastWakeActionMs = Date.now()
          if (this.state.zoom < 18) {
            this.state.zoom++
            if (this.state.widgets.status) {
              this.state.widgets.status.setProperty(prop.TEXT, 'Zoom ' + this.state.zoom + 'x')
            }
            this.scheduleNextPoll(100)
          }
        }
      })

      createWidget(widget.BUTTON, {
        x: zoomX,
        y: midY + s(4),
        w: zoomSz,
        h: zoomSz,
        radius: Math.round(zoomSz / 2),
        normal_color: 0x0a1322,
        press_color: 0x00a8ff,
        color: 0xffffff,
        text_size: s(24),
        text: '-',
        click_func: () => {
          this.state.lastWakeActionMs = Date.now()
          if (this.state.zoom > 14) {
            this.state.zoom--
            if (this.state.widgets.status) {
              this.state.widgets.status.setProperty(prop.TEXT, 'Zoom ' + this.state.zoom + 'x')
            }
            this.scheduleNextPoll(100)
          }
        }
      })

      // 6. BOTTOM FLOATING TRANSLUCENT GLASS PILL (Unified Telemetry + Optional Elevation Graph)
      const botPillW = IS_SQUARE ? SCREEN_W - s(44) : s(262)
      const botPillH = s(68)
      const botPillX = Math.round((SCREEN_W - botPillW) / 2)
      const botPillY = SCREEN_H - botPillH - (IS_SQUARE ? s(18) : s(26))
      const botRadius = IS_SQUARE ? s(24) : s(28)

      createWidget(widget.FILL_RECT, {
        x: botPillX,
        y: botPillY,
        w: botPillW,
        h: botPillH,
        radius: botRadius,
        color: 0x0a1322,
        alpha: 175
      })
      this.state.widgets.bottomDivider = createWidget(widget.STROKE_RECT, {
        x: botPillX,
        y: botPillY,
        w: botPillW,
        h: botPillH,
        radius: botRadius,
        line_width: 2,
        color: 0x38506e
      })

      const elevPad = s(18)
      const elevW = botPillW - elevPad * 2
      const elevH = botPillH - s(12)
      this.state.elevW = elevW
      this.state.elevH = elevH
      this.state.widgets.elevCanvas = createWidget(widget.CANVAS, {
        x: botPillX + elevPad,
        y: botPillY + s(6),
        w: elevW,
        h: elevH
      })

      // 3 crisp telemetry columns inside bottom pill (shared cleanly between Road & Trail/Elev!)
      const colPad = s(14)
      const colW = Math.floor((botPillW - colPad * 2) / 3)
      const rowY = botPillY + s(8)

      this.state.widgets.eta = createWidget(widget.TEXT, {
        x: botPillX + colPad,
        y: rowY,
        w: colW,
        h: s(30),
        color: 0x00ff88,
        text_size: s(20),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '--'
      })

      this.state.widgets.totalDist = createWidget(widget.TEXT, {
        x: botPillX + colPad + colW,
        y: rowY,
        w: colW,
        h: s(30),
        color: 0xffffff,
        text_size: s(20),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '--'
      })

      this.state.widgets.speed = createWidget(widget.TEXT, {
        x: botPillX + colPad + colW * 2,
        y: rowY,
        w: colW,
        h: s(30),
        color: 0xff9100,
        text_size: s(20),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: '0 km/j'
      })

      this.state.widgets.status = createWidget(widget.TEXT, {
        x: botPillX + s(16),
        y: botPillY + s(40),
        w: botPillW - s(32),
        h: s(22),
        color: 0x9fb3c8,
        text_size: s(15),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: 'Menghubungkan...'
      })

      // Tap bottom pill to toggle Elevation Graph vs Road Telemetry
      const toggleFooterMode = () => {
        this.state.preferRoadFooter = !this.state.preferRoadFooter
        this.state.lastElevKey = ''
        this.state.lastWakeActionMs = Date.now()
      }
      this.state.widgets.status.addEventListener(event.CLICK_UP, toggleFooterMode)
      this.state.widgets.totalDist.addEventListener(event.CLICK_UP, toggleFooterMode)

      // 7. AMOLED AUTO SCREEN-OFF BATTERY SAVER CURTAIN (pure black, wakes on turn or tap)
      this.state.widgets.sleepOverlay = createWidget(widget.FILL_RECT, {
        x: 0,
        y: 0,
        w: SCREEN_W,
        h: SCREEN_H,
        color: 0x000000
      })
      this.state.widgets.sleepOverlay.setProperty(prop.VISIBLE, false)
      this.state.widgets.sleepOverlay.addEventListener(event.CLICK_UP, () => {
        this.setSleepCurtain(false)
      })

      this.state.widgets.sleepText = createWidget(widget.TEXT, {
        x: s(40),
        y: Math.round(SCREEN_H / 2) - s(30),
        w: SCREEN_W - s(80),
        h: s(60),
        color: 0x334e68,
        text_size: s(20),
        align_h: align.CENTER_H,
        align_v: align.CENTER_V,
        text: 'Hemat Baterai\nKetuk / Tunggu Belokan'
      })
      this.state.widgets.sleepText.setProperty(prop.VISIBLE, false)
      this.state.widgets.sleepText.addEventListener(event.CLICK_UP, () => {
        this.setSleepCurtain(false)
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
      const reqPayload = {
        method: 'GET_NAV',
        mapSeq: this.state.mapSeq,
        zoom: this.state.zoom
      }
      if (this.state.pendingNorthUp === 0 || this.state.pendingNorthUp === 1) {
        reqPayload.northUp = this.state.pendingNorthUp
        this.state.pendingNorthUp = -1
      }
      this.request(reqPayload, { timeout: 5000 })
        .then((res) => {
          if (this.state.destroyed) return
          if (res && res.ok && res.data) {
            this.updateUI(res.data)
          } else {
            const msg = res && res.error ? res.error : 'Server HP mati'
            this.state.widgets.status.setProperty(prop.TEXT, msg)
          }
          const nextDelay = this.state.isScreenSleeping ? 2000 : 1000
          this.scheduleNextPoll(nextDelay)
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
      this.state.autoScreenOff = nav.autoScreenOff !== false
      const serverNorthUp = Boolean(nav.northUp)
      if (this.state.pendingNorthUp === -1) {
        this.state.northUpLocked = serverNorthUp
      }
      this.updateSpeedLimitUI(nav)

      // Rotate mini compass when heading or lock state changes
      const hdg = typeof nav.heading === 'number' ? nav.heading : 0
      const hdgBucket = Math.round(hdg / 5) * 2 + (this.state.northUpLocked ? 1 : 0)
      if (this.state.lastHeadingBucket !== hdgBucket) {
        this.state.lastHeadingBucket = hdgBucket
        drawCompassNeedle(w.compassCanvas, hdg, this.state.northUpLocked)
      }

      if (!nav.active) {
        this.setSleepCurtain(false)
        if (this.state.lastManeuver !== 'idle') {
          this.state.lastManeuver = 'idle'
          drawManeuverIcon(w.arrowCanvas, 'idle', false)
        }
        w.distTurn.setProperty(prop.COLOR, 0xffffff)
        w.distTurn.setProperty(prop.TEXT, 'Siap')
        if (w.topDivider) w.topDivider.setProperty(prop.COLOR, 0x38506e)
        if (w.bottomDivider) w.bottomDivider.setProperty(prop.COLOR, 0x38506e)
        w.street.setProperty(prop.TEXT, 'Pilih tujuan / GPX di HP')
        w.turnBarFill.setProperty(prop.W, s(8))
        w.hrPillBg.setProperty(prop.VISIBLE, false)
        w.hrPillBorder.setProperty(prop.VISIBLE, false)
        w.hrPaceText.setProperty(prop.TEXT, '')
        w.wpPillBg.setProperty(prop.VISIBLE, false)
        w.wpName.setProperty(prop.TEXT, '')
        w.wpDist.setProperty(prop.TEXT, '')
        w.wpClimb.setProperty(prop.TEXT, '')
        w.elevCanvas.setProperty(prop.VISIBLE, false)
        w.elevCanvas.clear({ x: 0, y: 0, w: this.state.elevW, h: this.state.elevH })
        w.eta.setProperty(prop.VISIBLE, true)
        w.totalDist.setProperty(prop.VISIBLE, true)
        w.speed.setProperty(prop.VISIBLE, true)
        w.status.setProperty(prop.VISIBLE, true)
        w.eta.setProperty(prop.TEXT, '--')
        w.totalDist.setProperty(prop.TEXT, '--')
        w.speed.setProperty(prop.COLOR, 0x00e5ff)
        w.speed.setProperty(prop.TEXT, (nav.speedKmh || 0) + ' km/j')
        w.status.setProperty(prop.TEXT, (nav.vehicle || 'Motor') + ' • Terhubung')
        if (!this.state.hasRealMap) {
          this.drawMiniMap([])
        }
        return
      }

      // Smart Auto Screen-Off & Wake-on-Turn logic
      const now = Date.now()
      const wakeAlert = Boolean(nav.wakeAlert)
      if (this.state.autoScreenOff) {
        if (wakeAlert) {
          if (this.state.isScreenSleeping) {
            this.vibrateShort()
          }
          this.setSleepCurtain(false)
        } else if (now - this.state.lastWakeActionMs > 12000) {
          this.setSleepCurtain(true)
        }
      } else {
        this.setSleepCurtain(false)
        this.state.keepAwakeTicks++
        if (this.state.keepAwakeTicks >= 40) {
          this.state.keepAwakeTicks = 0
          this.keepScreenAwake(60000)
        }
      }

      const isTrail = Boolean(nav.trailMode)
      const isHeadingBack = Boolean(nav.headingBack)
      const isOffRoute = Boolean(nav.offRoute)
      const isBike = nav.vehicle === 'Sepeda'
      const maneuver = nav.maneuver || 'straight'
      const manKey = maneuver + (isTrail ? '_t' : '_r')
      if (this.state.lastManeuver !== manKey) {
        this.state.lastManeuver = manKey
        drawManeuverIcon(w.arrowCanvas, maneuver, isTrail)
      }

      const isHeadingBackBanner = isHeadingBack && nav.nextStreet === 'Heading back'
      if (isOffRoute) {
        w.distTurn.setProperty(prop.TEXT, 'Keluar Jalur')
        w.distTurn.setProperty(prop.COLOR, 0xff3b30)
        w.street.setProperty(prop.TEXT, 'Kembali ' + (nav.offRouteDist || 0) + ' m')
        if (w.topDivider) w.topDivider.setProperty(prop.COLOR, 0xff3b30)
        if (now - this.state.lastOverspeedVibMs > 15000) {
          this.state.lastOverspeedVibMs = now
          this.vibrateDouble()
        }
      } else {
        w.distTurn.setProperty(prop.COLOR, 0xffffff)
        if (w.topDivider && !nav.overspeed) w.topDivider.setProperty(prop.COLOR, 0x38506e)
        w.distTurn.setProperty(
          prop.TEXT,
          isHeadingBackBanner ? 'Balik Start' : formatDistance(nav.distanceToTurn)
        )
        w.street.setProperty(
          prop.TEXT,
          isHeadingBackBanner ? 'Kembali ke Start' : (nav.nextStreet || nav.streetName || 'Ikuti rute')
        )
      }

      // Orange turn progress bar
      const pct = Math.max(5, Math.min(100, nav.turnProgress || 20))
      w.turnBarFill.setProperty(prop.W, Math.max(s(10), Math.round((this.state.turnBarMaxW * pct) / 100)))

      // Mid-Left Floating Glass Pill: HR/Pace (Trail/Bike) + Optional Next Waypoint Pill
      if (isTrail) {
        const altMetric = isBike ? (Math.round(nav.speedKmh || 0) + ' km/j') : (nav.paceText || '--:--')
        const showHr = !this.state.showPaceInsteadOfHr && this.state.heartRate > 0
        const hrLabel = showHr ? ('♥ ' + this.state.heartRate) : altMetric
        w.hrPillBg.setProperty(prop.VISIBLE, true)
        w.hrPillBorder.setProperty(prop.VISIBLE, true)
        w.hrPaceText.setProperty(prop.TEXT, hrLabel)
        w.hrPaceText.setProperty(prop.COLOR, showHr ? 0xff5252 : 0x00e5ff)

        const wpName = nav.nextWpName || ''
        if (wpName) {
          w.wpPillBg.setProperty(prop.VISIBLE, true)
          w.wpName.setProperty(prop.TEXT, wpName.slice(0, 11))
          w.wpDist.setProperty(prop.TEXT, formatDistance(nav.nextWpDist))
          w.wpClimb.setProperty(prop.TEXT, nav.nextWpClimb > 0 ? '↑ ' + nav.nextWpClimb + ' m' : '')
        } else {
          w.wpPillBg.setProperty(prop.VISIBLE, false)
          w.wpName.setProperty(prop.TEXT, '')
          w.wpDist.setProperty(prop.TEXT, '')
          w.wpClimb.setProperty(prop.TEXT, '')
        }
      } else {
        w.hrPillBg.setProperty(prop.VISIBLE, false)
        w.hrPillBorder.setProperty(prop.VISIBLE, false)
        w.hrPaceText.setProperty(prop.TEXT, '')
        w.wpPillBg.setProperty(prop.VISIBLE, false)
        w.wpName.setProperty(prop.TEXT, '')
        w.wpDist.setProperty(prop.TEXT, '')
        w.wpClimb.setProperty(prop.TEXT, '')
      }

      // Bottom Floating Glass Pill: Unified Clean Telemetry + Subtle Elevation Graph behind text
      const hasElevGraph = Boolean(nav.hasElevation && nav.elevBins && nav.elevBins.length >= 4 && !this.state.preferRoadFooter)
      w.eta.setProperty(prop.VISIBLE, true)
      w.totalDist.setProperty(prop.VISIBLE, true)
      w.speed.setProperty(prop.VISIBLE, true)
      w.status.setProperty(prop.VISIBLE, true)

      const distStr = formatDistance(nav.totalDistance)
      const arrivalStr = nav.arrivalTime || formatEta(nav.etaSeconds)
      const veh = nav.vehicle || 'Nav'
      const bat = this.state.autoScreenOff ? ' • 🔋' : ''

      if (hasElevGraph) {
        w.elevCanvas.setProperty(prop.VISIBLE, true)
        w.status.setProperty(prop.VISIBLE, false)
        const elevKey = nav.elevBins.join(',')
        if (this.state.lastElevKey !== elevKey) {
          this.state.lastElevKey = elevKey
          drawElevationGraph(w.elevCanvas, nav.elevBins, this.state.elevW, this.state.elevH)
        }
        const showDescent = isHeadingBack && (nav.descentAhead || 0) > (nav.climbAhead || 0)
        const elevTxt = showDescent ? '↓ ' + (nav.descentAhead || 0) + ' m' : '↑ ' + (nav.climbAhead || 0) + ' m'
        w.eta.setProperty(prop.COLOR, 0x00ff88)
        w.eta.setProperty(prop.TEXT, distStr)
        w.totalDist.setProperty(prop.COLOR, 0xffffff)
        w.totalDist.setProperty(prop.TEXT, arrivalStr)
        w.speed.setProperty(prop.COLOR, 0xff9100)
        w.speed.setProperty(prop.TEXT, elevTxt)
      } else {
        w.elevCanvas.setProperty(prop.VISIBLE, false)
        w.status.setProperty(prop.VISIBLE, true)
        w.eta.setProperty(prop.COLOR, 0x00ff88)
        w.eta.setProperty(prop.TEXT, distStr)
        w.totalDist.setProperty(prop.COLOR, 0xffffff)
        w.totalDist.setProperty(prop.TEXT, arrivalStr)
        w.speed.setProperty(prop.COLOR, nav.overspeed ? 0xff3b30 : 0x00e5ff)
        w.speed.setProperty(prop.TEXT, Math.round(nav.speedKmh || 0) + ' km/j')
        w.status.setProperty(prop.TEXT, veh + ' • ' + formatEta(nav.etaSeconds) + bat)
      }

      if (!this.state.hasRealMap) {
        this.drawMiniMap(nav.routePoints || [])
      }
      this.checkVibrationAlert(nav)
    },

    updateSpeedLimitUI(nav) {
      const w = this.state.widgets
      const limit = !nav.trailMode && typeof nav.speedLimit === 'number' ? nav.speedLimit : 0
      const overspeed = Boolean(nav.overspeed && limit > 0)
      const signKey = limit + '_' + (overspeed ? '1' : '0')
      const signSz = s(52)
      const half = Math.round(signSz / 2)

      if (this.state.lastSpeedSignKey !== signKey) {
        this.state.lastSpeedSignKey = signKey
        if (w.speedSignCanvas && w.speedSignText) {
          w.speedSignCanvas.clear({ x: 0, y: 0, w: signSz, h: signSz })
          if (limit > 0) {
            w.speedSignCanvas.drawCircle({
              center_x: half,
              center_y: half,
              radius: s(24),
              color: 0xe53935
            })
            w.speedSignCanvas.drawCircle({
              center_x: half,
              center_y: half,
              radius: s(18),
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

        const speedColor = overspeed ? 0xff3b30 : 0x00e5ff
        const divColor = overspeed ? 0xff3b30 : 0x38506e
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
      const cy = Math.round(SCREEN_H * 0.56)
      const scale = (SCREEN_W / 480) * 1.4

      canvas.clear({ x: 0, y: 0, w: SCREEN_W, h: SCREEN_H })

      if (points && points.length >= 2) {
        canvas.setPaint({ color: 0x2196f3, line_width: Math.max(5, s(8)) })
        for (let i = 0; i < points.length - 1; i++) {
          const p1 = points[i]
          const p2 = points[i + 1]
          if (!p1 || !p2 || p1.length < 2 || p2.length < 2) continue
          canvas.drawLine({
            x1: Math.round(cx + p1[0] * scale),
            y1: Math.round(cy + p1[1] * scale),
            x2: Math.round(cx + p2[0] * scale),
            y2: Math.round(cy + p2[1] * scale),
            color: 0x2196f3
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
      const m = nav.maneuver || 'straight'
      if (m === 'straight' || m === 'idle') return
      const d = nav.distanceToTurn
      const stepKey = m + '_' + (nav.nextStreet || '')

      if (d <= 30 && this.state.lastAlertKey !== stepKey + '_30') {
        this.state.lastAlertKey = stepKey + '_30'
        this.setSleepCurtain(false)
        this.vibrateShort()
      } else if (
        d > 30 &&
        d <= 120 &&
        this.state.lastAlertKey !== stepKey + '_120' &&
        this.state.lastAlertKey !== stepKey + '_30'
      ) {
        this.state.lastAlertKey = stepKey + '_120'
        this.setSleepCurtain(false)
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
      if (this.state.hrSensor && this.state.hrCallback) {
        try {
          this.state.hrSensor.offCurrentChange(this.state.hrCallback)
        } catch (e) {}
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

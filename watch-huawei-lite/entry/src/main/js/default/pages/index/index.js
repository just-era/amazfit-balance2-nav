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

function gradeColorStr(code) {
  if (code >= 4) return '#FF453A'
  if (code === 3) return '#FF9F0A'
  if (code === 2) return '#FFD60A'
  return '#30D158'
}

export default {
  data: {
    isRect: true,
    scrW: '408px',
    scrH: '480px',
    topPillLeft: '18px',
    topPillTop: '16px',
    topPillW: '372px',
    topPillH: '86px',
    topRadius: '26px',
    topRowW: '348px',
    topTextW: '286px',
    barMaxW: '320px',
    turnBarW: '24px',
    speedLeft: '12px',
    trailTop: '112px',
    compassLeft: '350px',
    compassTop: '112px',
    midY: '214px',
    zoomLeft: '350px',
    zoomTop: '191px',
    botPillLeft: '18px',
    botPillTop: '394px',
    botPillW: '372px',
    botPillH: '70px',
    botRadius: '24px',
    botInnerW: '348px',
    metricW: '112px',
    hasMap: false,
    mapSrc: '',
    distTurn: 'Siap',
    distColor: '#FFFFFF',
    streetName: 'Buka app Android',
    etaText: '-- mnt',
    totalDistText: '--',
    arrivalClock: '--:--',
    speedText: '0 km/j',
    statusText: 'Menghubungkan...',
    hasSpeedLimit: false,
    speedLimit: 0,
    speedLimitText: '',
    overspeed: false,
    dividerColor: '#38506E',
    speedSignBg: '#FFFFFF',
    speedSignText: '#0B0F14',
    speedColor: '#00E5FF',
    showTrailHud: false,
    paceLabel: '',
    hasWaypoint: false,
    wpName: '',
    wpDistText: '',
    hasWpClimb: false,
    wpClimbText: '',
    showElevGraph: false,
    showRoadFooter: true,
    elevAheadText: '',
    isSleeping: false,
    northUpLocked: false,
    compassBtnText: 'N',
    compassBorderColor: '#38506E',
    compassTextColor: '#FFFFFF',
    zoom: 16,
    lastManeuver: '',
    lastAlertKey: '',
    lastOverspeedVibMs: 0
  },

  p2pClient: null,
  wearInitTimer: null,
  arrowDrawTimer: null,
  preferRoadFooter: false,
  autoScreenOff: true,
  lastWakeMs: 0,
  barMaxWNum: 320,
  botInnerWNum: 348,
  lastElevBins: [],

  applyScreenGeometry(w, h, isCircle) {
    const sw = (w && w >= 240) ? Math.round(w) : 408
    const sh = (h && h >= 240) ? Math.round(h) : 480
    const rect = !isCircle && (sw !== sh)
    this.isRect = rect
    this.scrW = sw + 'px'
    this.scrH = sh + 'px'

    // Opsi B Floating Glass Pills — safe squircle margins on Watch Fit 5 (rect) & centered pills on GT (round)
    const topPillW = rect ? (sw - 36) : Math.round(sw * 0.56)
    const topPillH = 86
    const topPillLeft = Math.round((sw - topPillW) / 2)
    const topPillTop = rect ? 16 : 24
    const topRadius = rect ? 26 : 30
    const topRowW = Math.max(170, topPillW - 24)
    const topTextW = Math.max(106, topRowW - 60)
    const barMaxW = Math.max(120, topPillW - 52)

    const botPillW = rect ? (sw - 36) : Math.round(sw * 0.58)
    const botPillH = 70
    const botPillLeft = Math.round((sw - botPillW) / 2)
    const botPillTop = sh - botPillH - (rect ? 16 : 24)
    const botRadius = rect ? 24 : 28
    const botInnerW = Math.max(170, botPillW - 24)
    const metricW = Math.floor(botInnerW / 3)
    const midCenter = Math.round(sh / 2)

    this.barMaxWNum = barMaxW
    this.botInnerWNum = botInnerW
    this.topPillLeft = topPillLeft + 'px'
    this.topPillTop = topPillTop + 'px'
    this.topPillW = topPillW + 'px'
    this.topPillH = topPillH + 'px'
    this.topRadius = topRadius + 'px'
    this.topRowW = topRowW + 'px'
    this.topTextW = topTextW + 'px'
    this.barMaxW = barMaxW + 'px'

    this.speedLeft = (rect ? 12 : 18) + 'px'
    this.trailTop = (topPillTop + topPillH + 10) + 'px'
    this.compassLeft = (sw - 44 - (rect ? 14 : 62)) + 'px'
    this.compassTop = (topPillTop + topPillH + 10) + 'px'
    this.midY = (midCenter - 26) + 'px'
    this.zoomLeft = (sw - 46 - (rect ? 12 : 18)) + 'px'
    this.zoomTop = (midCenter - 49) + 'px'

    this.botPillLeft = botPillLeft + 'px'
    this.botPillTop = botPillTop + 'px'
    this.botPillW = botPillW + 'px'
    this.botPillH = botPillH + 'px'
    this.botRadius = botRadius + 'px'
    this.botInnerW = botInnerW + 'px'
    this.metricW = metricW + 'px'
  },

  onInit() {
    this.lastWakeMs = Date.now()
    try {
      device.getInfo({
        success: (info) => {
          if (info) {
            const isCircle = info.screenShape === 'circle'
            this.applyScreenGeometry(info.windowWidth || 408, info.windowHeight || 480, isCircle)
          }
        }
      })
    } catch (e) {}

    this.setKeepScreen(true)
    this.initWearEngine()
  },

  setKeepScreen(keepOn) {
    try {
      brightness.setKeepScreenOn({ keepScreenOn: keepOn })
    } catch (e) {}
  },

  setSleepMode(sleeping) {
    if (this.isSleeping === sleeping) return
    this.isSleeping = sleeping
    if (sleeping) {
      this.setKeepScreen(false)
    } else {
      this.lastWakeMs = Date.now()
      this.setKeepScreen(true)
    }
  },

  wakeFromSleep() {
    this.setSleepMode(false)
  },

  toggleFooterMode() {
    this.lastWakeMs = Date.now()
    this.preferRoadFooter = !this.preferRoadFooter
    if (!this.preferRoadFooter && this.lastElevBins.length >= 4) {
      this.showElevGraph = true
      this.showRoadFooter = false
      setTimeout(() => {
        this.drawElevationProfile(this.lastElevBins)
      }, 60)
    } else {
      this.showElevGraph = false
      this.showRoadFooter = true
    }
  },

  onReady() {
    this.scheduleArrowDraw()
  },

  onShow() {
    this.lastWakeMs = Date.now()
    this.scheduleArrowDraw()
  },

  scheduleArrowDraw() {
    this.drawManeuverArrow(this.lastManeuver || 'idle', this.showTrailHud)
    if (this.arrowDrawTimer) {
      clearTimeout(this.arrowDrawTimer)
    }
    this.arrowDrawTimer = setTimeout(() => {
      this.arrowDrawTimer = null
      this.drawManeuverArrow(this.lastManeuver || 'idle', this.showTrailHud)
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
    this.setKeepScreen(false)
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
    this.autoScreenOff = nav.autoScreenOff !== false
    const locked = Boolean(nav.northUp)
    this.northUpLocked = locked
    this.compassBtnText = locked ? 'N*' : 'N'
    this.compassBorderColor = locked ? '#FFD60A' : '#38506E'
    this.compassTextColor = locked ? '#FFD60A' : '#FFFFFF'
    const isTrail = Boolean(nav.trailMode)
    const isHeadingBack = Boolean(nav.headingBack)
    const limit = (!isTrail && typeof nav.speedLimit === 'number') ? nav.speedLimit : 0
    const over = Boolean(nav.overspeed && limit > 0)
    this.speedLimit = limit
    this.hasSpeedLimit = limit > 0
    this.speedLimitText = limit > 0 ? String(limit) : ''
    this.overspeed = over
    this.dividerColor = over ? '#FF3B30' : '#38506E'
    this.speedSignBg = over ? '#FFEBEE' : '#FFFFFF'
    this.speedSignText = over ? '#D50000' : '#0B0F14'
    this.speedColor = over ? '#FF3B30' : '#00E5FF'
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
      this.setSleepMode(false)
      this.showTrailHud = false
      this.showElevGraph = false
      this.showRoadFooter = true
      this.distTurn = 'Siap'
      this.distColor = '#FFFFFF'
      this.streetName = 'Pilih tujuan / GPX di HP'
      this.turnBarW = '10px'
      this.etaText = '--'
      this.totalDistText = '--'
      this.arrivalClock = '--:--'
      this.speedText = Math.round(nav.speedKmh || 0) + ' km/j'
      this.statusText = (nav.vehicle || 'Motor') + ' • Terhubung'
      if (this.lastManeuver !== 'idle') {
        this.lastManeuver = 'idle'
        this.drawManeuverArrow('idle', false)
      }
      return
    }

    // Smart Auto Screen-Off & Wake-on-Turn
    const now = Date.now()
    if (this.autoScreenOff) {
      if (nav.wakeAlert) {
        if (this.isSleeping) this.vibrateShort()
        this.setSleepMode(false)
      } else if (now - this.lastWakeMs > 12000) {
        this.setSleepMode(true)
      }
    } else {
      this.setSleepMode(false)
    }

    const maneuver = nav.maneuver || 'straight'
    if (this.lastManeuver !== maneuver) {
      this.lastManeuver = maneuver
      this.drawManeuverArrow(maneuver, isTrail)
    }

    const isOffRoute = Boolean(nav.offRoute)
    const isBike = nav.vehicle === 'Sepeda'
    const isHbBanner = isHeadingBack && nav.nextStreet === 'Heading back'
    if (isOffRoute) {
      this.distTurn = 'Keluar Jalur'
      this.distColor = '#FF3B30'
      this.streetName = 'Kembali ' + (nav.offRouteDist || 0) + ' m ke rute'
      this.dividerColor = '#FF3B30'
      if (now - this.lastOverspeedVibMs > 15000) {
        this.lastOverspeedVibMs = now
        this.vibrateDouble()
      }
    } else {
      this.distColor = '#FFFFFF'
      this.distTurn = isHbBanner ? 'Balik Start' : formatDistance(nav.distanceToTurn)
      this.streetName = isHbBanner ? 'Kembali ke Start' : (nav.nextStreet || nav.streetName || 'Ikuti rute')
    }
    const pct = Math.max(5, Math.min(100, nav.turnProgress || 20))
    this.turnBarW = Math.max(10, Math.round((this.barMaxWNum * pct) / 100)) + 'px'

    this.etaText = formatEta(nav.etaSeconds)
    this.totalDistText = formatDistance(nav.totalDistance)
    this.arrivalClock = nav.arrivalTime || this.etaText
    this.speedText = Math.round(nav.speedKmh || 0) + ' km/j'
    this.statusText = (nav.vehicle || 'Nav') + ' • ' + this.etaText

    // Trail / Cycling HUD
    this.showTrailHud = isTrail
    if (isTrail) {
      this.paceLabel = isBike ? (Math.round(nav.speedKmh || 0) + ' km/j') : (nav.paceText || '--:--')
      const wpName = nav.nextWpName || ''
      this.hasWaypoint = wpName.length > 0
      this.wpName = wpName
      this.wpDistText = wpName ? formatDistance(nav.nextWpDist) : ''
      this.hasWpClimb = wpName.length > 0 && (nav.nextWpClimb || 0) > 0
      this.wpClimbText = this.hasWpClimb ? ('↑ ' + nav.nextWpClimb + ' m') : ''
    }

    // Steepness-Colored Elevation Profile Footer
    const bins = nav.elevBins || []
    this.lastElevBins = bins
    const wantElev = Boolean(nav.hasElevation && bins.length >= 4 && !this.preferRoadFooter)
    this.showElevGraph = wantElev
    this.showRoadFooter = !wantElev
    if (wantElev) {
      const showDesc = isHeadingBack && (nav.descentAhead || 0) > (nav.climbAhead || 0)
      this.elevAheadText = showDesc ? ('↓ ' + (nav.descentAhead || 0) + ' m') : ('↑ ' + (nav.climbAhead || 0) + ' m')
      setTimeout(() => {
        this.drawElevationProfile(bins)
      }, 40)
    }

    this.checkTurnVibration(nav)
  },

  drawElevationProfile(bins) {
    try {
      const el = (this.$refs && this.$refs.elevCanvas) ||
        (typeof this.$element === 'function' ? this.$element('elevCanvas') : null)
      if (!el || typeof el.getContext !== 'function') return
      const ctx = el.getContext('2d')
      if (!ctx) return

      const w = this.botInnerWNum || 348
      const h = 56
      ctx.fillStyle = '#0A1322'
      ctx.fillRect(0, 0, w, h)
      if (!bins || bins.length < 4) return

      const count = Math.floor(bins.length / 2)
      const padX = 10
      const colW = Math.max(2, Math.floor((w - padX * 2) / count))
      const maxBarH = h - 10

      for (let i = 0; i < count; i++) {
        const hPct = Math.max(8, Math.min(100, bins[i * 2] || 15))
        const grade = bins[i * 2 + 1] || 1
        const barH = Math.max(4, Math.round((hPct / 100) * maxBarH))
        ctx.fillStyle = gradeColorStr(grade)
        ctx.fillRect(padX + i * colW, h - barH, colW + 1, barH)
      }

      // White current position pin
      const firstPct = Math.max(8, Math.min(100, bins[0] || 20))
      const pinTop = Math.max(4, h - Math.round((firstPct / 100) * maxBarH) - 10)
      ctx.strokeStyle = '#FFFFFF'
      ctx.lineWidth = 2
      ctx.beginPath()
      ctx.moveTo(padX + 2, pinTop)
      ctx.lineTo(padX + 2, h)
      ctx.stroke()
      ctx.fillStyle = '#FFFFFF'
      ctx.beginPath()
      ctx.arc(padX + 2, pinTop, 3, 0, Math.PI * 2)
      ctx.fill()
    } catch (e) {}
  },

  zoomIn() {
    this.lastWakeMs = Date.now()
    if (this.zoom < 18) {
      this.zoom++
      this.sendZoomCommand(this.zoom)
    }
  },

  zoomOut() {
    this.lastWakeMs = Date.now()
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

  toggleCompassLock() {
    this.lastWakeMs = Date.now()
    const next = !this.northUpLocked
    this.northUpLocked = next
    this.compassBtnText = next ? 'N*' : 'N'
    this.compassBorderColor = next ? '#FFD60A' : '#38506E'
    this.compassTextColor = next ? '#FFD60A' : '#FFFFFF'
    this.statusText = next ? 'Kunci Utara' : 'Kompas Aktif'
    this.vibrateShort()
    if (!this.p2pClient) return
    try {
      const builder = new Builder()
      builder.setDescription(JSON.stringify({ cmd: 'toggleCompass' }))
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
    const m = nav.maneuver || 'straight'
    if (m === 'straight' || m === 'idle') return
    const d = nav.distanceToTurn
    const stepKey = m + '_' + (nav.nextStreet || '')
    if (d <= 30 && this.lastAlertKey !== stepKey + '_30') {
      this.lastAlertKey = stepKey + '_30'
      this.setSleepMode(false)
      this.vibrateShort()
    } else if (d > 30 && d <= 120 && this.lastAlertKey !== stepKey + '_120' && this.lastAlertKey !== stepKey + '_30') {
      this.lastAlertKey = stepKey + '_120'
      this.setSleepMode(false)
      this.vibrateShort()
    }
  },

  drawManeuverArrow(maneuver, isTrail) {
    try {
      const el = (this.$refs && this.$refs.arrowCanvas) ||
        (typeof this.$element === 'function' ? this.$element('arrowCanvas') : null)
      if (!el || typeof el.getContext !== 'function') return
      const ctx = el.getContext('2d')
      if (!ctx) return

      ctx.fillStyle = '#0A1322'
      ctx.fillRect(0, 0, 50, 50)
      const col = isTrail ? '#FFFFFF' : '#00FF88'
      ctx.strokeStyle = col
      ctx.fillStyle = col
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
        ctx.arc(26, 26, 8, 0, Math.PI * 2)
        ctx.fill()
        return
      }
      if (maneuver === 'arrive') {
        ctx.strokeStyle = '#FFC107'
        line(15, 10, 15, 44)
        ctx.fillStyle = '#00FF88'
        ctx.fillRect(17, 10, 24, 16)
        return
      }
      if (maneuver === 'turn-left') {
        line(35, 42, 35, 22); line(35, 22, 11, 22); line(11, 22, 20, 13); line(11, 22, 20, 31)
        return
      }
      if (maneuver === 'turn-right') {
        line(17, 42, 17, 22); line(17, 22, 41, 22); line(41, 22, 32, 13); line(41, 22, 32, 31)
        return
      }
      if (maneuver === 'slight-left') {
        line(34, 42, 34, 28); line(34, 28, 15, 11); line(15, 11, 28, 11); line(15, 11, 15, 24)
        return
      }
      if (maneuver === 'slight-right') {
        line(18, 42, 18, 28); line(18, 28, 37, 11); line(37, 11, 24, 11); line(37, 11, 37, 24)
        return
      }
      if (maneuver === 'sharp-left') {
        line(35, 42, 35, 14); line(35, 14, 13, 35); line(13, 35, 13, 23); line(13, 35, 25, 35)
        return
      }
      if (maneuver === 'sharp-right') {
        line(17, 42, 17, 14); line(17, 14, 39, 35); line(39, 35, 39, 23); line(39, 35, 27, 35)
        return
      }
      if (maneuver === 'uturn') {
        line(37, 42, 37, 14); line(37, 14, 15, 14); line(15, 14, 15, 38); line(15, 38, 8, 30); line(15, 38, 22, 30)
        return
      }
      if (maneuver === 'roundabout') {
        ctx.beginPath()
        ctx.arc(26, 26, 11, 0, Math.PI * 2)
        ctx.stroke()
        line(26, 37, 26, 46); line(26, 15, 26, 6)
        return
      }

      line(26, 44, 26, 10); line(26, 10, 13, 23); line(26, 10, 39, 23)
    } catch (e) {}
  }
}

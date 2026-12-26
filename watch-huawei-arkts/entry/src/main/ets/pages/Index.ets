import { common } from '@kit.AbilityKit';
import { display } from '@kit.ArkUI';
import { util } from '@kit.ArkTS';
import { fileUri } from '@kit.CoreFileKit';
import { vibrator } from '@kit.SensorServiceKit';
import { wearEngine } from '@kit.WearEngine';

// Package name & SHA-256 fingerprint of your Android Companion app (without colons).
// Replace PHONE_FINGERPRINT with the SHA-256 fingerprint registered in AppGallery Connect.
const PHONE_PKG_NAME: string = 'id.amazfit.navcompanion';
const PHONE_FINGERPRINT: string = '7E85A88D2DE3CD6AA37D88A5EA8A9083BB51876C4496AD02CFC934B61701BF7E';

interface NavPayload {
  active?: boolean;
  maneuver?: string;
  distanceToTurn?: number;
  nextStreet?: string;
  streetName?: string;
  etaSeconds?: number;
  totalDistance?: number;
  speedKmh?: number;
  vehicle?: string;
  arrivalTime?: string;
  speedLimit?: number;
  overspeed?: boolean;
  zoom?: number;
}

function formatDistance(meters?: number): string {
  if (meters === undefined || meters === null || isNaN(meters)) {
    return '--';
  }
  if (meters >= 1000) {
    return `${(meters / 1000).toFixed(1)} km`;
  }
  return `${Math.round(meters)} m`;
}

function formatEta(seconds?: number): string {
  if (seconds === undefined || seconds === null || isNaN(seconds) || seconds <= 0) {
    return '--';
  }
  const mins = Math.max(1, Math.round(seconds / 60));
  if (mins >= 60) {
    return `${Math.floor(mins / 60)}j ${mins % 60}m`;
  }
  return `${mins} mnt`;
}

@Entry
@Component
struct Index {
  @State isRect: boolean = false;
  @State mapUri: string = '';
  @State distTurn: string = 'Siap';
  @State streetName: string = 'Buka app Android';
  @State etaText: string = '-- mnt';
  @State totalDistText: string = '-- km';
  @State speedText: string = '0 km/j';
  @State statusText: string = 'Menghubungkan Wear Engine...';
  @State speedLimit: number = 0;
  @State overspeed: boolean = false;
  @State zoom: number = 16;

  private canvasSettings: RenderingContextSettings = new RenderingContextSettings(true);
  private arrowCtx: CanvasRenderingContext2D = new CanvasRenderingContext2D(this.canvasSettings);
  private p2pClient: wearEngine.P2pClient | undefined = undefined;
  private peerDeviceId: string = '';
  private lastManeuver: string = 'idle';
  private lastAlertKey: string = '';
  private lastOverspeedVibMs: number = 0;
  private lastCrownZoomMs: number = 0;

  private readonly messageCallback = (msg: Uint8Array): void => {
    try {
      const decoder = util.TextDecoder.create('utf-8');
      const raw = decoder.decodeToString(msg);
      if (!raw) {
        return;
      }
      const nav = JSON.parse(raw) as NavPayload;
      this.applyNavPayload(nav);
    } catch (_e) {
      // Ignore malformed packets
    }
  };

  private readonly fileCallback = (p2pFile: wearEngine.P2pFile): void => {
    try {
      const filePath = p2pFile.file?.path;
      if (filePath && filePath.length > 0) {
        this.mapUri = fileUri.getUriFromPath(filePath);
      }
    } catch (_e) {
      // Ignore file URI error
    }
  };

  aboutToAppear(): void {
    this.detectScreenShape();
    this.initWearEngine();
  }

  aboutToDisappear(): void {
    this.cleanupWearEngine();
  }

  private detectScreenShape(): void {
    try {
      const disp = display.getDefaultDisplaySync();
      this.isRect = disp.width !== disp.height;
    } catch (_e) {
      this.isRect = false;
    }
  }

  private getPeerAppInfo(): wearEngine.AppInfo {
    const fp = PHONE_FINGERPRINT.startsWith('YOUR_') ? '' : PHONE_FINGERPRINT;
    return {
      bundleName: PHONE_PKG_NAME,
      fingerprint: fp
    };
  }

  private async initWearEngine(): Promise<void> {
    if (!canIUse('SystemCapability.Health.WearEngine')) {
      this.statusText = 'Wear Engine tidak tersedia';
      return;
    }
    try {
      const ctx = getContext(this) as common.UIAbilityContext;
      const deviceClient = wearEngine.getDeviceClient(ctx);
      const devices = await deviceClient.getConnectedDevices();
      if (!devices || devices.length === 0) {
        this.statusText = 'HP belum terhubung';
        return;
      }
      this.peerDeviceId = devices[0].randomId;
      this.p2pClient = wearEngine.getP2pClient(ctx);

      const appParam: wearEngine.P2pAppParam = {
        remoteApp: this.getPeerAppInfo(),
        transformLocalAppInfo: false
      };
      await this.p2pClient.registerMessageReceiver(this.peerDeviceId, appParam, this.messageCallback);
      await this.p2pClient.registerFileReceiver(this.peerDeviceId, appParam, this.fileCallback);
      this.statusText = 'Siap • Menunggu rute HP';
    } catch (_e) {
      this.statusText = 'Menunggu izin Wear Engine';
    }
  }

  private cleanupWearEngine(): void {
    if (!this.p2pClient || !this.peerDeviceId) {
      return;
    }
    const appParam: wearEngine.P2pAppParam = {
      remoteApp: this.getPeerAppInfo(),
      transformLocalAppInfo: false
    };
    this.p2pClient.unregisterMessageReceiver(this.peerDeviceId, appParam, this.messageCallback).catch(() => {});
    this.p2pClient.unregisterFileReceiver(this.peerDeviceId, appParam, this.fileCallback).catch(() => {});
  }

  private applyNavPayload(nav: NavPayload): void {
    const limit = typeof nav.speedLimit === 'number' ? nav.speedLimit : 0;
    const over = Boolean(nav.overspeed && limit > 0);
    this.speedLimit = limit;
    this.overspeed = over;

    if (typeof nav.zoom === 'number' && nav.zoom >= 14 && nav.zoom <= 18) {
      this.zoom = nav.zoom;
    }

    if (over) {
      const now = Date.now();
      if (now - this.lastOverspeedVibMs > 15000) {
        this.lastOverspeedVibMs = now;
        this.vibrateDouble();
      }
    }

    if (!nav.active) {
      this.distTurn = 'Siap';
      this.streetName = 'Pilih tujuan di HP';
      this.etaText = '--';
      this.totalDistText = '--';
      this.speedText = `${Math.round(nav.speedKmh ?? 0)} km/j`;
      this.statusText = `${nav.vehicle ?? 'Motor'} • Terhubung`;
      if (this.lastManeuver !== 'idle') {
        this.lastManeuver = 'idle';
        this.drawManeuverArrow('idle');
      }
      return;
    }

    const maneuver = nav.maneuver ?? 'straight';
    if (this.lastManeuver !== maneuver) {
      this.lastManeuver = maneuver;
      this.drawManeuverArrow(maneuver);
    }

    this.distTurn = formatDistance(nav.distanceToTurn);
    this.streetName = nav.nextStreet || nav.streetName || 'Ikuti rute';
    this.etaText = formatEta(nav.etaSeconds);
    this.totalDistText = formatDistance(nav.totalDistance);
    this.speedText = `${Math.round(nav.speedKmh ?? 0)} km/j`;
    this.statusText = `${nav.vehicle ?? 'Nav'}${nav.arrivalTime ? ` • Tiba ${nav.arrivalTime}` : ' • Aktif'}`;

    this.checkTurnVibration(nav);
  }

  private zoomIn(): void {
    if (this.zoom < 18) {
      this.zoom += 1;
      this.sendZoomCommand(this.zoom);
    }
  }

  private zoomOut(): void {
    if (this.zoom > 14) {
      this.zoom -= 1;
      this.sendZoomCommand(this.zoom);
    }
  }

  private sendZoomCommand(z: number): void {
    this.statusText = `Zoom ${z}x`;
    if (!this.p2pClient || !this.peerDeviceId) {
      return;
    }
    try {
      const encoder = new util.TextEncoder();
      const payload = encoder.encodeInto(JSON.stringify({ cmd: 'zoom', zoom: z }));
      const appParam: wearEngine.P2pAppParam = {
        remoteApp: this.getPeerAppInfo(),
        transformLocalAppInfo: false
      };
      this.p2pClient.sendMessage(this.peerDeviceId, appParam, payload).catch(() => {});
    } catch (_e) {
      // Ignore send errors
    }
  }

  private vibrateShort(): void {
    try {
      vibrator.startVibration(
        { type: 'time', duration: 180 },
        { id: 0, usage: 'alarm' }
      ).catch(() => {});
    } catch (_e) {
      // Ignore vibration errors
    }
  }

  private vibrateDouble(): void {
    this.vibrateShort();
    setTimeout(() => {
      this.vibrateShort();
    }, 350);
  }

  private checkTurnVibration(nav: NavPayload): void {
    const d = nav.distanceToTurn ?? 9999;
    const stepKey = `${nav.maneuver ?? ''}_${nav.nextStreet ?? ''}`;
    if (d <= 30 && this.lastAlertKey !== `${stepKey}_30`) {
      this.lastAlertKey = `${stepKey}_30`;
      this.vibrateShort();
    } else if (d > 30 && d <= 100 && this.lastAlertKey !== `${stepKey}_100` && this.lastAlertKey !== `${stepKey}_30`) {
      this.lastAlertKey = `${stepKey}_100`;
      this.vibrateShort();
    }
  }

  private drawLine(x1: number, y1: number, x2: number, y2: number): void {
    this.arrowCtx.beginPath();
    this.arrowCtx.moveTo(x1, y1);
    this.arrowCtx.lineTo(x2, y2);
    this.arrowCtx.stroke();
  }

  private drawManeuverArrow(maneuver: string): void {
    const ctx = this.arrowCtx;
    ctx.clearRect(0, 0, 44, 44);
    ctx.strokeStyle = '#00FF88';
    ctx.fillStyle = '#00FF88';
    ctx.lineWidth = 4;
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';

    if (maneuver === 'idle') {
      ctx.fillStyle = '#00E5FF';
      ctx.beginPath();
      ctx.arc(22, 22, 6, 0, Math.PI * 2);
      ctx.fill();
      return;
    }
    if (maneuver === 'arrive') {
      ctx.strokeStyle = '#FFC107';
      this.drawLine(12, 8, 12, 37);
      ctx.fillStyle = '#00FF88';
      ctx.fillRect(14, 8, 20, 13);
      return;
    }
    if (maneuver === 'turn-left') {
      this.drawLine(30, 36, 30, 18);
      this.drawLine(30, 18, 9, 18);
      this.drawLine(9, 18, 17, 10);
      this.drawLine(9, 18, 17, 26);
      return;
    }
    if (maneuver === 'turn-right') {
      this.drawLine(14, 36, 14, 18);
      this.drawLine(14, 18, 35, 18);
      this.drawLine(35, 18, 27, 10);
      this.drawLine(35, 18, 27, 26);
      return;
    }
    if (maneuver === 'slight-left') {
      this.drawLine(28, 36, 28, 24);
      this.drawLine(28, 24, 12, 10);
      this.drawLine(12, 10, 22, 10);
      this.drawLine(12, 10, 12, 20);
      return;
    }
    if (maneuver === 'slight-right') {
      this.drawLine(16, 36, 16, 24);
      this.drawLine(16, 24, 32, 10);
      this.drawLine(32, 10, 22, 10);
      this.drawLine(32, 10, 32, 20);
      return;
    }
    if (maneuver === 'sharp-left') {
      this.drawLine(32, 36, 32, 12);
      this.drawLine(32, 12, 10, 30);
      this.drawLine(10, 30, 19, 30);
      this.drawLine(10, 30, 11, 21);
      return;
    }
    if (maneuver === 'sharp-right') {
      this.drawLine(12, 36, 12, 12);
      this.drawLine(12, 12, 34, 30);
      this.drawLine(34, 30, 25, 30);
      this.drawLine(34, 30, 33, 21);
      return;
    }
    if (maneuver === 'uturn') {
      this.drawLine(30, 36, 30, 16);
      ctx.beginPath();
      ctx.arc(22, 16, 8, 0, Math.PI, true);
      ctx.stroke();
      this.drawLine(14, 16, 14, 32);
      this.drawLine(14, 32, 8, 25);
      this.drawLine(14, 32, 20, 25);
      return;
    }
    if (maneuver === 'roundabout') {
      this.drawLine(22, 38, 22, 29);
      ctx.beginPath();
      ctx.arc(22, 21, 8, 0, Math.PI * 2);
      ctx.stroke();
      this.drawLine(22, 13, 22, 6);
      this.drawLine(22, 6, 17, 11);
      this.drawLine(22, 6, 27, 11);
      return;
    }
    // straight / default
    this.drawLine(22, 36, 22, 9);
    this.drawLine(22, 9, 13, 18);
    this.drawLine(22, 9, 31, 18);
  }

  build() {
    Stack({ alignContent: Alignment.Center }) {
      // Full-screen real OpenStreetMap rendered by Android Companion
      if (this.mapUri.length > 0) {
        Image(this.mapUri)
          .width('100%')
          .height('100%')
          .objectFit(ImageFit.Cover)
          .syncLoad(true)
      }

      // Top HUD: Maneuver arrow + distance + street name
      Column() {
        Row({ space: 6 }) {
          Canvas(this.arrowCtx)
            .width(44)
            .height(44)
            .onReady(() => {
              this.drawManeuverArrow(this.lastManeuver);
            })

          Column({ space: 2 }) {
            Text(this.distTurn)
              .fontSize(20)
              .fontWeight(FontWeight.Bold)
              .fontColor('#FFFFFF')
              .maxLines(1)
              .textOverflow({ overflow: TextOverflow.Ellipsis })
            Text(this.streetName)
              .fontSize(12)
              .fontColor('#00E5FF')
              .maxLines(1)
              .textOverflow({ overflow: TextOverflow.Ellipsis })
          }
          .layoutWeight(1)
          .alignItems(HorizontalAlign.Start)
        }
        .width('100%')
        .padding({
          top: this.isRect ? 8 : 20,
          bottom: 6,
          left: this.isRect ? 12 : 34,
          right: this.isRect ? 12 : 34
        })
        .backgroundColor('#D9080D14')

        Divider()
          .color(this.overspeed ? '#FF3B30' : '#00E5FF')
          .strokeWidth(2)
      }
      .width('100%')
      .position({ x: 0, y: 0 })

      // Left red-white speed limit road sign badge
      if (this.speedLimit > 0) {
        Column() {
          Text(`${this.speedLimit}`)
            .fontSize(16)
            .fontWeight(FontWeight.Bold)
            .fontColor('#111111')
        }
        .width(44)
        .height(44)
        .borderRadius(22)
        .backgroundColor('#FFFFFF')
        .border({ width: 4, color: this.overspeed ? '#FF1744' : '#D50000' })
        .justifyContent(FlexAlign.Center)
        .alignItems(HorizontalAlign.Center)
        .position({ x: this.isRect ? 8 : 14, y: '41%' })
      }

      // Right zoom + / - buttons (in addition to Digital Crown)
      Column({ space: 8 }) {
        Button('+')
          .width(38)
          .height(38)
          .fontSize(20)
          .fontWeight(FontWeight.Bold)
          .fontColor('#FFFFFF')
          .backgroundColor('#CC0B121D')
          .border({ width: 1.5, color: '#00E5FF' })
          .borderRadius(19)
          .onClick(() => this.zoomIn())

        Button('-')
          .width(38)
          .height(38)
          .fontSize(20)
          .fontWeight(FontWeight.Bold)
          .fontColor('#FFFFFF')
          .backgroundColor('#CC0B121D')
          .border({ width: 1.5, color: '#00E5FF' })
          .borderRadius(19)
          .onClick(() => this.zoomOut())
      }
      .position({ x: this.isRect ? '80%' : '79%', y: '34%' })

      // Bottom HUD: ETA, total distance, speed & status
      Column() {
        Divider()
          .color(this.overspeed ? '#FF3B30' : '#00E5FF')
          .strokeWidth(2)

        Column({ space: 2 }) {
          Row() {
            Text(this.etaText)
              .fontSize(14)
              .fontWeight(FontWeight.Bold)
              .fontColor('#00FF88')
              .layoutWeight(1)
              .textAlign(TextAlign.Start)
            Text(this.totalDistText)
              .fontSize(13)
              .fontColor('#E2E8F0')
              .layoutWeight(1)
              .textAlign(TextAlign.Center)
            Text(this.speedText)
              .fontSize(13)
              .fontWeight(FontWeight.Bold)
              .fontColor(this.overspeed ? '#FF3B30' : '#00E5FF')
              .layoutWeight(1)
              .textAlign(TextAlign.End)
          }
          .width('100%')

          Text(this.statusText)
            .fontSize(11)
            .fontColor('#94A3B8')
            .maxLines(1)
            .textOverflow({ overflow: TextOverflow.Ellipsis })
            .textAlign(TextAlign.Center)
        }
        .width('100%')
        .padding({
          top: 5,
          bottom: this.isRect ? 8 : 20,
          left: this.isRect ? 12 : 34,
          right: this.isRect ? 12 : 34
        })
        .backgroundColor('#D9080D14')
      }
      .width('100%')
      .position({ x: 0, y: this.isRect ? '77%' : '74%' })
    }
    .width('100%')
    .height('100%')
    .backgroundColor('#05070B')
    .focusable(true)
    .defaultFocus(true)
    .onDigitalCrown((event: CrownEvent) => {
      // Support rotating watch crown on Huawei Watch 3 / 4 / 5 / 6 for map zoom
      const now = Date.now();
      if (now - this.lastCrownZoomMs < 350) {
        return;
      }
      if (event.degree > 2) {
        this.lastCrownZoomMs = now;
        this.zoomIn();
      } else if (event.degree < -2) {
        this.lastCrownZoomMs = now;
        this.zoomOut();
      }
    })
  }
}

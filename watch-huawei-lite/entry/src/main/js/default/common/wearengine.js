/**
 * Huawei Lite Wearable Wear Engine P2P JS Bridge.
 * Compatible with official Huawei Wear Engine Lite Wearable SDK (wearengine.js).
 * You may also replace this file directly with the official wearengine.js downloaded
 * from HUAWEI Developers > Wear Engine SDK (Lite Wearable) without changing index.js.
 */
import wearEngine from '@system.wearengine'

export class Builder {
  constructor() {
    this.messageInfo = ''
  }

  setDescription(description) {
    this.description = description
    return this
  }

  setMessage(data) {
    this.messageInfo = data
    return this
  }

  build() {
    return new Message(this)
  }
}

export class Message {
  constructor(builder) {
    this.builder = builder
    this.messageInfo = builder ? builder.messageInfo : ''
  }

  getData() {
    return this.messageInfo
  }
}

export class P2pClient {
  constructor() {
    this.peerPkgName = ''
    this.peerFingerPrint = ''
  }

  setPeerPkgName(pkgName) {
    this.peerPkgName = pkgName
  }

  setPeerFingerPrint(fingerPrint) {
    this.peerFingerPrint = fingerPrint
  }

  ping(obj) {
    if (!wearEngine || typeof wearEngine.ping !== 'function') {
      if (obj && obj.onFailure) obj.onFailure({ data: 'WearEngine unavailable', code: -1 })
      return
    }
    wearEngine.ping({
      srcPkgName: this.peerPkgName,
      onSuccess: () => {
        if (obj && obj.onSuccess) obj.onSuccess()
      },
      onFailure: (err) => {
        if (obj && obj.onFailure) obj.onFailure(err)
      },
      onPingResult: (res) => {
        if (obj && obj.onPingResult) obj.onPingResult(res)
      }
    })
  }

  registerReceiver(obj) {
    if (!wearEngine || typeof wearEngine.registerReceiver !== 'function') {
      if (obj && obj.onFailure) obj.onFailure({ data: 'WearEngine unavailable', code: -1 })
      return
    }
    wearEngine.registerReceiver({
      srcPkgName: this.peerPkgName,
      srcFingerPrint: this.peerFingerPrint,
      onSuccess: () => {
        if (obj && obj.onSuccess) obj.onSuccess()
      },
      onFailure: (err) => {
        if (obj && obj.onFailure) obj.onFailure(err)
      },
      onReceiveMessage: (data) => {
        if (obj && obj.onReceiveMessage) obj.onReceiveMessage(data)
      }
    })
  }

  unregisterReceiver(obj) {
    if (!wearEngine || typeof wearEngine.unregisterReceiver !== 'function') return
    wearEngine.unregisterReceiver({
      onSuccess: () => {
        if (obj && obj.onSuccess) obj.onSuccess()
      },
      onFailure: (err) => {
        if (obj && obj.onFailure) obj.onFailure(err)
      }
    })
  }

  send(message, obj) {
    if (!wearEngine || typeof wearEngine.send !== 'function') {
      if (obj && obj.onFailure) obj.onFailure({ data: 'WearEngine unavailable', code: -1 })
      return
    }
    const payload = message && typeof message.getData === 'function' ? message.getData() : String(message || '')
    wearEngine.send({
      srcPkgName: this.peerPkgName,
      srcFingerPrint: this.peerFingerPrint,
      message: payload,
      onSuccess: () => {
        if (obj && obj.onSuccess) obj.onSuccess()
      },
      onFailure: (err) => {
        if (obj && obj.onFailure) obj.onFailure(err)
      },
      onSendResult: (res) => {
        if (obj && obj.onSendResult) obj.onSendResult(res)
      },
      onSendProgress: (progress) => {
        if (obj && obj.onSendProgress) obj.onSendProgress(progress)
      }
    })
  }
}

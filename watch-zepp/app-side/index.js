import { messaging } from '@zos/ble'

const LOCAL_COMPANION_URL = 'http://127.0.0.1:8765/nav'

function strToArrayBuffer(str) {
  var utf8 = unescape(encodeURIComponent(str))
  var buf = new ArrayBuffer(utf8.length)
  var view = new Uint8Array(buf)
  for (var i = 0; i < utf8.length; i++) {
    view[i] = utf8.charCodeAt(i)
  }
  return buf
}

AppSideService({
  onInit() {
    console.log('Amazfit Nav Side Service initialized')
    messaging.peerSocket.addListener('message', function () {
      fetchAndSend()
    })
  },
  onRun() {},
  onDestroy() {
    console.log('Amazfit Nav Side Service destroyed')
  }
})

async function fetchAndSend() {
  try {
    var response = await fetch({
      url: LOCAL_COMPANION_URL,
      method: 'GET',
      timeout: 3000
    })
    var bodyStr =
      typeof response.body === 'string'
        ? response.body
        : JSON.stringify(response.body)
    messaging.peerSocket.send(strToArrayBuffer(bodyStr))
  } catch (err) {
    var errPayload = JSON.stringify({
      active: false,
      error: 'Companion app unreachable'
    })
    messaging.peerSocket.send(strToArrayBuffer(errPayload))
  }
}

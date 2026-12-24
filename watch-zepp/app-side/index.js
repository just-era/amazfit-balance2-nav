const LOCAL_COMPANION_URL = 'http://127.0.0.1:8765/nav'

function strToArrayBuffer(str) {
  var bytes = []
  for (var i = 0; i < str.length; i++) {
    var c = str.charCodeAt(i)
    if (c < 0x80) {
      bytes.push(c)
    } else if (c < 0x800) {
      bytes.push(0xc0 | (c >> 6), 0x80 | (c & 0x3f))
    } else {
      bytes.push(0xe0 | (c >> 12), 0x80 | ((c >> 6) & 0x3f), 0x80 | (c & 0x3f))
    }
  }
  var buf = new ArrayBuffer(bytes.length)
  var view = new Uint8Array(buf)
  for (var j = 0; j < bytes.length; j++) {
    view[j] = bytes[j]
  }
  return buf
}

var sideTimer = null

AppSideService({
  onInit() {
    console.log('Amazfit Nav Side Service initialized')
    try {
      messaging.peerSocket.addListener('message', function () {
        fetchAndSend()
      })
    } catch (e) {}

    fetchAndSend()
    if (!sideTimer) {
      sideTimer = setInterval(function () {
        fetchAndSend()
      }, 1500)
    }
  },
  onRun() {
    fetchAndSend()
  },
  onDestroy() {
    if (sideTimer) {
      clearInterval(sideTimer)
      sideTimer = null
    }
  }
})

async function fetchAndSend() {
  try {
    var response = await fetch({
      url: LOCAL_COMPANION_URL,
      method: 'GET'
    })
    var bodyStr =
      typeof response.body === 'string'
        ? response.body
        : JSON.stringify(response.body)
    messaging.peerSocket.send(strToArrayBuffer(bodyStr))
  } catch (err) {
    var errMsg = err && err.message ? err.message : String(err)
    var errPayload = JSON.stringify({
      active: false,
      error: 'HP: ' + errMsg.slice(0, 32)
    })
    try {
      messaging.peerSocket.send(strToArrayBuffer(errPayload))
    } catch (e2) {}
  }
}

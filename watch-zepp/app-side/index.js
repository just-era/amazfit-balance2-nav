import { BaseSideService } from '@zeppos/zml/base-side'

const LOCAL_COMPANION_URL = 'http://127.0.0.1:8765/nav'

AppSideService(
  BaseSideService({
    onInit() {
      console.log('Amazfit Nav Side Service initialized')
    },

    onRequest(req, res) {
      if (req.method === 'GET_NAV') {
        fetchNavigationData(res)
      } else {
        res(null, { error: 'Unknown method' })
      }
    },

    onDestroy() {
      console.log('Amazfit Nav Side Service destroyed')
    }
  })
)

async function fetchNavigationData(res) {
  try {
    const response = await fetch({
      url: LOCAL_COMPANION_URL,
      method: 'GET',
      timeout: 3000
    })

    const body =
      typeof response.body === 'string'
        ? JSON.parse(response.body)
        : response.body

    res(null, { ok: true, data: body })
  } catch (err) {
    res(null, {
      ok: false,
      error: 'Companion app unreachable',
      detail: String(err)
    })
  }
}

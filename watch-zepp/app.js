import { BaseApp } from '@zeppos/zml/base-app'

App(
  BaseApp({
    globalData: {},
    onCreate(options) {
      console.log('Amazfit Nav app created')
    },
    onDestroy(options) {
      console.log('Amazfit Nav app destroyed')
    }
  })
)

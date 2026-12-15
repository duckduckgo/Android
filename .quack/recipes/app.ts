/// <reference path="../quack.d.ts" />
import quack from "quack"

quack.recipe({
  id: "app.setup",
  description: "Clear app data, download the privacy config, skip onboarding and open the app",
  run() {
    quack.device.shell(`pm clear ${quack.app.package}`)
    quack.device.shell(`am set-standby-bucket ${quack.app.package} active`)
    const deadline = Date.now() + 10_000
    for (;;) {
      try {
        quack.runAction("privacy_config.download")
        break
      } catch (error) {
        if (Date.now() >= deadline) throw error
        quack.wait("1s")
      }
    }
    quack.runAction("onboarding.skip")
    quack.app.open()
  },
})

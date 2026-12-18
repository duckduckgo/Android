/// <reference path="../quack.d.ts" />
import quack from "quack";
import { retry } from "../helpers";

quack.recipe({
  id: "app.setup",
  description: "Clear app data, download the privacy config, skip onboarding and open the app",
  run() {
    quack.device.shell(`pm clear ${quack.app.package}`);
    quack.device.shell(`am set-standby-bucket ${quack.app.package} active`);
    retry(() => quack.runAction("privacy_config.download"), { minAttempts: 3, minDurationMs: 10_000 });
    quack.runAction("onboarding.skip");
    quack.app.open();
  },
});

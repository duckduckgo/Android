/// <reference path="./quack.d.ts" />
import quack from "quack";

export function retry<T>(block: () => T, { minAttempts, minDurationMs }: { minAttempts: number; minDurationMs: number }): T {
  const start = Date.now();
  for (let attempt = 1; ; attempt++) {
    try {
      return block();
    } catch (error) {
      const attemptsDone = attempt >= minAttempts;
      const timeDone = Date.now() - start >= minDurationMs;
      if (attemptsDone && timeDone) throw error;
      quack.wait("1s");
    }
  }
}

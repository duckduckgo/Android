// Recipe types written by `quack init`. Running `quack init` again replaces this file, so don't edit it.

/** Adds a message to the run's logs. Values are converted to strings and separated by spaces. */
interface Console { log(...values: unknown[]): void }
declare var console: Console

declare module "quack" {
  /** A supported JSON value. Large integer tokens decode as bigint. */
  export type JsonValue = null | boolean | number | bigint | string | JsonValue[] | { [key: string]: JsonValue }

  /** A literal action argument. Shared preparation validates the action's declared type and range. */
  export type Arg = string | number | bigint | boolean | string[]

  /** A log emitted by an action before its terminal outcome. */
  export interface Log {
    message: string
    data?: JsonValue
  }

  /** A successful action's message, optional data, and ordered logs. */
  export interface ActionResult<T = JsonValue> {
    message: string
    data?: T
    logs: Log[]
  }

  /** A failed helper or action. Data is absent unless the failure supplied it. */
  export interface QuackError extends Error {
    readonly code: string
    readonly data?: JsonValue
    readonly exitCode?: number
    readonly stdout?: string
    readonly stderr?: string
  }

  interface ParamTypes {
    string: string
    number: number
    bigint: bigint
    boolean: boolean
    string_list: string[]
    enum: string
  }

  interface ParamBase<K extends keyof ParamTypes> {
    type: K
    description?: string
    default?: ParamTypes[K]
    required?: boolean
    env?: string
    hints?: string[]
  }

  /** A recipe input declaration. Bigints have arbitrary magnitude; numbers must be finite. */
  export type Param =
    | ParamBase<"string" | "number" | "bigint" | "boolean" | "string_list">
    | (ParamBase<"enum"> & { choices: string[] })

  /** Resolved recipe inputs without inherited properties. Optional absent parameters are undefined. */
  export type Args<P extends Record<string, Param>> = {
    [K in keyof P]: P[K] extends { default: unknown } | { required: true }
      ? ParamTypes[P[K]["type"]]
      : ParamTypes[P[K]["type"]] | undefined
  }

  /** A supported result tree. Functions, symbols and non-JSON object types are excluded. */
  export type Returnable<T> = T extends null | boolean | number | bigint | string | undefined | void
    ? T
    : T extends Date | ((...args: never[]) => unknown)
      ? never
      : T extends readonly (infer U)[]
        ? readonly Returnable<U>[]
        : T extends object
          ? { [K in keyof T]: Returnable<T[K]> }
          : never

  /** Registers recipes and supplies synchronous action and host helpers. */
  export interface Quack {
    /** Registers a recipe during module initialization. Registration returns no handle. */
    recipe<const P extends Record<string, Param> = {}, R = void>(definition: {
      id: string
      description?: string
      params?: P
      run(args: Args<P>): R & NoInfer<Returnable<R>>
    }): void

    /** Runs an action. T describes expected data without runtime validation. */
    runAction<T = JsonValue>(id: string, args?: Record<string, Arg>): ActionResult<T>

    /** Emits an ordered log. Omitted data differs from explicit null. */
    log(message: string, data?: JsonValue): void

    /** Waits for nonnegative integer milliseconds or a duration such as "500ms". */
    wait(duration: number | string): void

    /** Fails the recipe with the supplied message, code, and optional data. */
    fail(message: string, options?: { code?: string; data?: JsonValue }): never

    readonly QuackError: new (message: string, options?: { code?: string; data?: JsonValue }) => QuackError

    /** Captured host environment. Missing values are undefined. */
    readonly env: Readonly<Record<string, string | undefined>>

    readonly host: {
      /** Runs a host command in the prepared directory. Returns stdout or throws with command output on failure. */
      exec(command: string): string
    }

    readonly app: {
      readonly package: string
      /** Opens the selected app in the foreground. */
      open(): void
    }

    readonly device: {
      readonly serial: string
      /** Runs a shell command on the selected device. Returns stdout or throws on failure. */
      shell(command: string): string
    }
  }

  const quack: Quack
  export default quack
}

// `process` for the preload modules (esbuild `inject`: free references to
// `process` resolve to this export). process.platform is also replaced at
// build time with "android" (esbuild `define`), so checks such as
// `process.platform !== 'linux'` fold to constants.

import os from './os.js'

export const process = {
    platform: 'android',
    get arch() {
        return os.arch();
    },
    env: {},
    versions: {},
    argv: [],
    cwd: () => '/'
}

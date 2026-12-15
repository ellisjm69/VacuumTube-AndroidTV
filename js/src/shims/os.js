// `os` for the preload modules. Only hostname() is used (cast-label.js names the
// device in YouTube's cast list); on Android that is the device name from Settings.

const bridge = require('../bridge')

let deviceInfo = null;
function info() {
    if (!deviceInfo) {
        try {
            deviceInfo = bridge.sendSync('vt:device-info') || {}
        } catch (err) {
            console.error('[vt-os] device info unavailable', err)
            deviceInfo = {}
        }
    }

    return deviceInfo;
}

module.exports = {
    hostname: () => info().deviceName || 'Android TV',
    platform: () => 'android',
    arch: () => info().arch || 'arm64',
    type: () => 'Linux',
    release: () => info().osRelease || '',
    EOL: '\n'
}

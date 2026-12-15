// Only advertise video codecs the device decodes in hardware.
//
// WebView says yes to a codec whenever any decoder exists, software ones included, so on a
// device with only a software AV1 decoder (Chromecast with Google TV) YouTube picks AV1 and
// drops frames. Native lists the codec families that have a hardware decoder
// (VideoDecoders.kt); AV1 and VP9 are refused when they aren't on that list, so YouTube
// falls back to the next one, as the official app does. H.264 is never refused: it's the
// fallback of last resort. If native couldn't read the decoder list, nothing is filtered.

const bridge = require('../bridge')

const GATED = [ 'av01', 'vp09', 'vp9' ]

function blockedFamilies(hardware) {
    if (!Array.isArray(hardware)) return [];

    const blocked = []
    if (!hardware.includes('av01')) blocked.push('av01')
    if (!hardware.includes('vp09')) blocked.push('vp09', 'vp9')
    return blocked;
}

function install() {
    let hardware = null
    try {
        hardware = bridge.sendSync('vt:device-info')?.hardwareDecoders
    } catch (err) {
        console.error('[vt-android] device info unavailable', err)
    }

    const blocked = blockedFamilies(hardware)
    if (blocked.length === 0) return;

    console.info(`[vt-android] hardware video decoders: ${hardware.join(', ') || 'none'}; not offering ${blocked.filter((f) => f !== 'vp9').join(', ')}`)

    //codec families named in a MIME type's codecs= parameter (or a bare codec string)
    const isBlocked = (type) => {
        const match = /codecs\s*=\s*"?([^";]*)/i.exec(String(type))
        const codecs = (match ? match[1] : String(type)).split(',').map((c) => c.trim().toLowerCase())
        return codecs.some((codec) => blocked.some((family) => codec === family || codec.startsWith(family + '.')));
    }

    const mse = window.MediaSource
    if (mse?.isTypeSupported) {
        const isTypeSupported = mse.isTypeSupported
        mse.isTypeSupported = function (type) {
            return isBlocked(type) ? false : isTypeSupported.call(mse, type);
        }
    }

    const proto = window.HTMLMediaElement?.prototype
    if (proto?.canPlayType) {
        const canPlayType = proto.canPlayType
        proto.canPlayType = function (type) {
            return isBlocked(type) ? '' : canPlayType.call(this, type);
        }
    }

    const capabilities = navigator.mediaCapabilities
    if (capabilities?.decodingInfo) {
        const decodingInfo = capabilities.decodingInfo.bind(capabilities)
        capabilities.decodingInfo = function (config) {
            if (isBlocked(config?.video?.contentType)) {
                return Promise.resolve({ supported: false, smooth: false, powerEfficient: false, configuration: config });
            }
            return decodingInfo(config);
        }
    }
}

module.exports = { install, blockedFamilies, GATED }

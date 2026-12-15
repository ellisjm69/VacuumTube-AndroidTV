// `electron` for the bundled preload modules: ipcRenderer and shell, backed by the native bridge.
// The channels native accepts are allowlisted in app/.../bridge/BridgeChannels.kt.

const bridge = require('../bridge')

const ipcRenderer = {
    sendSync(channel, ...args) {
        return bridge.sendSync(channel, args);
    },

    invoke(channel, ...args) {
        return bridge.invoke(channel, args);
    },

    send(channel, ...args) {
        bridge.send(channel, args)
    },

    on(channel, listener) {
        bridge.on(channel, listener)
        return ipcRenderer;
    },

    once(channel, listener) {
        const wrapped = (...args) => {
            bridge.off(channel, wrapped)
            listener(...args)
        }

        bridge.on(channel, wrapped)
        return ipcRenderer;
    },

    off(channel, listener) {
        bridge.off(channel, listener)
        return ipcRenderer;
    },

    removeListener(channel, listener) {
        bridge.off(channel, listener)
        return ipcRenderer;
    },

    removeAllListeners(channel) {
        bridge.offAll(channel)
        return ipcRenderer;
    }
}

const shell = {
    //a TV usually has no browser, so native shows the link instead of opening it
    openExternal(url) {
        return bridge.invoke('vt:open-external', [ String(url) ]);
    }
}

module.exports = {
    ipcRenderer,
    shell
}

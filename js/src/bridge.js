// JS side of the native bridge that replaces Electron IPC.
//
// Native injects this bundle with addDocumentStartJavaScript, prefixed with
//     globalThis.__vtBoot = { token: "<random per app process>", ... };
// The token proves to the native side that a call came from this bundle (it is
// only ever injected into https://www.youtube.com documents). It is read and
// removed before any page script runs.
//
// JS -> native:   VacuumTubeAndroid.sendSync / invoke / send   (addJavascriptInterface)
// native -> JS:   window.__vtEmit(channel, argsJson)            (evaluateJavascript)

const NATIVE = 'VacuumTubeAndroid'
const EMIT = '__vtEmit'
const INVOKE_RESULT = '__vt:invoke-result'

const boot = globalThis.__vtBoot || {}
try {
    delete globalThis.__vtBoot;
} catch {}

const token = boot.token || ''
const native = globalThis[NATIVE]

const listeners = new Map() //channel -> Set<listener>
const pending = new Map() //invoke id -> { resolve, reject }
let nextInvokeId = 1;

function available() {
    return !!native && !!token;
}

function decode(result, channel) {
    let parsed;
    try {
        parsed = JSON.parse(result)
    } catch {
        throw new Error(`[vt-bridge] ${channel}: native returned invalid JSON`);
    }

    if (!parsed || parsed.ok !== true) {
        throw new Error(`[vt-bridge] ${channel}: ${parsed?.error || 'failed'}`);
    }

    return parsed.value;
}

function sendSync(channel, args = []) {
    if (!available()) {
        console.error(`[vt-bridge] sendSync(${channel}) with no native bridge`)
        return undefined;
    }

    return decode(native.sendSync(token, channel, JSON.stringify(args)), channel);
}

function invoke(channel, args = []) {
    if (!available()) return Promise.reject(new Error(`[vt-bridge] invoke(${channel}) with no native bridge`));

    return new Promise((resolve, reject) => {
        const id = nextInvokeId++;
        pending.set(id, { resolve, reject, channel })

        try {
            native.invoke(token, channel, JSON.stringify(args), id)
        } catch (err) {
            pending.delete(id)
            reject(err)
        }
    });
}

function send(channel, args = []) {
    if (!available()) return;

    try {
        native.send(token, channel, JSON.stringify(args))
    } catch (err) {
        console.error(`[vt-bridge] send(${channel}) failed`, err)
    }
}

function on(channel, listener) {
    if (!listeners.has(channel)) listeners.set(channel, new Set())
    listeners.get(channel).add(listener)
}

function off(channel, listener) {
    listeners.get(channel)?.delete(listener)
}

function offAll(channel) {
    if (channel === undefined) {
        listeners.clear()
    } else {
        listeners.delete(channel)
    }
}

function emit(channel, argsJson) {
    let args;
    try {
        args = JSON.parse(argsJson)
        if (!Array.isArray(args)) args = [ args ]
    } catch (err) {
        console.error(`[vt-bridge] bad payload for ${channel}`, err)
        return;
    }

    if (channel === INVOKE_RESULT) {
        const [ { id, ok, value, error } ] = args;
        const call = pending.get(id)
        if (!call) return;

        pending.delete(id)
        if (ok) {
            call.resolve(value)
        } else {
            call.reject(new Error(`[vt-bridge] ${call.channel}: ${error || 'failed'}`))
        }

        return;
    }

    const set = listeners.get(channel)
    if (!set) return;

    const event = { sender: null, senderId: 0 } //what an Electron IpcRendererEvent looks like to these modules
    for (const listener of [ ...set ]) {
        try {
            listener(event, ...args)
        } catch (err) {
            console.error(`[vt-bridge] listener for ${channel} failed`, err)
        }
    }
}

//only the first copy of the bundle in this window defines it (it can't be replaced afterwards)
if (!Object.prototype.hasOwnProperty.call(window, EMIT)) {
    Object.defineProperty(window, EMIT, {
        value: emit,
        writable: false,
        configurable: false,
        enumerable: false
    })
}

module.exports = {
    available,
    sendSync,
    invoke,
    send,
    on,
    off,
    offAll,
    boot
}

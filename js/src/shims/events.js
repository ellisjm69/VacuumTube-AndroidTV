// minimal node `events` EventEmitter

class EventEmitter {
    constructor() {
        this._events = new Map()
    }

    on(name, listener) {
        if (!this._events.has(name)) this._events.set(name, [])
        this._events.get(name).push(listener)
        return this;
    }

    addListener(name, listener) {
        return this.on(name, listener);
    }

    prependListener(name, listener) {
        if (!this._events.has(name)) this._events.set(name, [])
        this._events.get(name).unshift(listener)
        return this;
    }

    once(name, listener) {
        const wrapped = (...args) => {
            this.off(name, wrapped)
            listener.apply(this, args)
        }

        wrapped.listener = listener;
        return this.on(name, wrapped);
    }

    off(name, listener) {
        const list = this._events.get(name)
        if (!list) return this;

        const index = list.findIndex((l) => l === listener || l.listener === listener)
        if (index !== -1) list.splice(index, 1)
        if (list.length === 0) this._events.delete(name)

        return this;
    }

    removeListener(name, listener) {
        return this.off(name, listener);
    }

    removeAllListeners(name) {
        if (name === undefined) {
            this._events.clear()
        } else {
            this._events.delete(name)
        }

        return this;
    }

    emit(name, ...args) {
        const list = this._events.get(name)
        if (!list || list.length === 0) {
            if (name === 'error') throw args[0] instanceof Error ? args[0] : new Error(String(args[0]));
            return false;
        }

        for (const listener of [ ...list ]) {
            listener.apply(this, args)
        }

        return true;
    }

    listenerCount(name) {
        return this._events.get(name)?.length ?? 0;
    }

    listeners(name) {
        return (this._events.get(name) || []).map((l) => l.listener || l);
    }

    eventNames() {
        return [ ...this._events.keys() ];
    }

    setMaxListeners() {
        return this;
    }
}

module.exports = EventEmitter;
module.exports.EventEmitter = EventEmitter;
module.exports.default = EventEmitter;

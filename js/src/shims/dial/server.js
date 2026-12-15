// stub for upstream h5vcc/dial/server.js. Same shape as the real class so leanback
// can construct it and register routes, but nothing is ever served.
module.exports = class DialServer {
    constructor(appName) {
        this.appName = appName;
        this.basePath = `/apps/${appName}`
    }

    onGet() {}
    onPost() {}
    onDelete() {}
}

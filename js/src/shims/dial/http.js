// stub for upstream h5vcc/dial/http.js (node http + dgram, unavailable in a WebView).
// DIAL casting needs a native SSDP/HTTP server; out of scope for v1.
module.exports = {
    server: null,
    port: null,
    route() {},
    baseFor() {
        return null;
    },
    listen() {
        return Promise.reject(new Error('DIAL is not available on Android TV in this version'));
    }
}

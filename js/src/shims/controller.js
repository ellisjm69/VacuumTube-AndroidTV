// stub for upstream util/controller.js, used by the settings overlay's input.
//
// Upstream polls navigator.getGamepads() and turns buttons into overlay actions.
// On Android a gamepad's buttons and d-pad already arrive as key events, which
// MainActivity maps to Enter/Escape/arrows. Polling the Gamepad API as well would
// act on every press twice, so this emitter never fires.
const { EventEmitter } = require('events')
module.exports = new EventEmitter()

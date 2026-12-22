// The worklet collects mono audio in bounded chunks. It never sends audio to the speaker.
class MockRoundCapture extends AudioWorkletProcessor {
  constructor() {
    super()
    this.pending = new Float32Array(2048)
    this.size = 0
    this.port.onmessage = (event) => {
      if (event.data === 'flush') {
        if (this.size) this.port.postMessage(this.pending.slice(0, this.size))
        this.port.postMessage('done')
      }
    }
  }
  process(inputs) {
    const data = inputs[0]?.[0]
    if (!data) return true
    let cursor = 0
    while (cursor < data.length) {
      const take = Math.min(this.pending.length - this.size, data.length - cursor)
      this.pending.set(data.subarray(cursor, cursor + take), this.size)
      this.size += take
      cursor += take
      if (this.size === this.pending.length) {
        this.port.postMessage(this.pending)
        this.size = 0
      }
    }
    return true
  }
}
registerProcessor('mockround-capture', MockRoundCapture)

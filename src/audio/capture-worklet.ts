// Mic (or test file) -> 16 kHz mono -> ring buffer shared with the ML worker.
// Without crossOriginIsolated there is no SharedArrayBuffer: blocks go to the worker over a MessagePort instead.
import { Resampler } from './resample'
import { ringWrite, type Ring } from './ring'

interface Opts { ring?: Ring }

class Capture extends AudioWorkletProcessor {
  private readonly rs = new Resampler(sampleRate)
  private readonly out = new Float32Array(this.rs.maxOut(128))
  private readonly ring?: Ring
  private port2?: MessagePort
  private started = false

  constructor(options: AudioWorkletNodeOptions) {
    super()
    this.ring = (options.processorOptions as Opts | undefined)?.ring
    this.port.onmessage = (e: MessageEvent<MessagePort>) => { this.port2 = e.data }
  }

  process(inputs: Float32Array[][]): boolean {
    const ch = inputs[0]?.[0]
    if (!ch) return true
    if (!this.started) {
      this.started = true
      if (this.ring) this.ring.clock[0] = currentTime
      else this.port2?.postMessage({ type: 'clock', t0: currentTime })
    }
    const n = this.rs.process(ch, this.out)
    if (n === 0) return true
    if (this.ring) ringWrite(this.ring, this.out, n)
    else this.port2?.postMessage({ type: 'pcm', pcm: this.out.slice(0, n) })
    return true
  }
}

registerProcessor('capture', Capture)

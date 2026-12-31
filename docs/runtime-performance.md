# Runtime performance

## Startup and background work

Routing waits for the existing migration and profile decision. The splash animation no longer
adds a fixed 900 ms fade-in, 1,200 ms hold and 500 ms fade-out before navigation. The dashboard
constructs each tab's ViewModel on first use, deferring analytics and model refreshes.
Memory maintenance resolves its dependencies on the existing IO coroutine.

Theme, active provider, wake-word and chat permission displays observe individual settings.
They skip credential reads and suppress repeated values. Credential migration and action
authorization still run through their existing paths. Wake-word detection remains opt-in.
A recognizer failure now retries after 1, 2, 4, 8, 16 and then 30 seconds. Normal results,
silence, no match and restarting listening reset the backoff. A persistent service failure
can therefore take up to 30 seconds to recover after the service becomes available.

## UI and memory

Screen collectors pause below the STARTED lifecycle state. Hidden social and log tabs
stop requesting their lists after the existing subscription grace period. Graph decoding,
sorting and tier counts run on a background dispatcher. A graph snapshot expires after
five seconds with no subscribers. Search reuses the sorted list and preserves its order.
The idle voice orb schedules no pulse. Active pulses, thinking dots and the waveform
update graphics layers or drawing without resizing transcript content on every frame.

## On-device output accounting

Previously each delta copied and rescanned the entire accumulated reply. Both paths now
process each UTF-16 unit once. A digit can increase the preceding character's cost, including
across chunk boundaries. Two flags carry the previous character's classification.
Streaming forwards chunks without retaining the reply. Completion builds only the requested
answer. Prompt guards, chunk boundaries, session cleanup and model parameters are unchanged.

| JVM path | Median time per synthetic reply | Median thread allocation |
| --- | ---: | ---: |
| Previous collector | 30.898 ms | 8,506,000 bytes |
| Incremental completion | 0.121 ms | 27,456 bytes |
| Incremental streaming | 0.091 ms | 520 bytes |

Measured on Windows with OpenJDK 21, one synchronous coroutine and a prebuilt array
of 2,048 identical four-character ASCII chunks (abc followed by a space). Each collection
used a 4,096-token cap, checked that 8,192 characters arrived, and consumed the text
without printing it. Each path ran in its own JVM with 30 warmups and 51 timed iterations.
Allocation uses the current thread's ThreadMXBean counter. The previous collector came from
commit f03e588. These figures exclude model loading, native decoding, network and rendering.
They do not predict device memory use or tokens per second.

## Verification

Run `./gradlew testDebugUnitTest assembleDebug lintDebug`. The regression tests cover
routing, transcript bounds, graph ordering and filtering, wake-word retry timing,
preference isolation, token boundaries and cancellation.

For device measurements, use the same hardware, thermal conditions, model and prompt for
both builds. Compare cold and warm time to an interactive chat, missed frames during
scrolling and dictation, memory after leaving the graph, idle power with wake word separately
off and on, time to first token and steady-state generation rate. Avoid real conversations
or credentials in traces. See [history query measurements](history-performance.md) for
the independent database benchmarks.

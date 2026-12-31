# Runtime performance

## Startup and background work

Routing waits for the existing migration and profile decision. While that work is
pending, only the splash content is composed. The navigation graph starts at
the resolved screen. A legacy splash route remains for saved stacks. The splash animation no longer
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
The chat wipe dialog observes a Room count only while open and keeps deletion
disabled until the first count arrives. It never loads or sorts the list of chat titles.
Macro and long-term memory confirmations use the same loading safeguard. They
reuse the category lists before search filtering. Long-term memories are selected
on a background dispatcher. Both lists expire five seconds after the last subscriber leaves.
The idle voice orb schedules no pulse. Active pulses, thinking dots and the waveform
update graphics layers or drawing without resizing transcript content on every frame.
The accessibility overlay animates only when it draws a glow (thinking, listening
or speaking). Its visibility follows one preference. The shared logo decodes at
512 × 341 pixels on every density, with each view controlling the display size.

The chat screen shares one active session ID between the transcript, error cards
and task indicators. Opening the picker subscribes to all session titles. Closing
it cancels that subscription. The picker composes only a window of rows for lists
over eight chats. The transcript releases its cached list after five
seconds without readers. Message and picker conversions run off the main thread.
Agent planning, fact extraction and provider selection resolve on first use.
Cloud-only startup skips the initial engine release. Leaving on-device mode
and memory-pressure notifications still release the engine.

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

## Emulator comparison

The Android runtime benchmark workflow compares two debug builds on the same fresh
API 26 or 36 emulator. Both APIs compare with the PR base. Two additional API 36
jobs compare with the previous PR head on a follow-up push, falling back to
the PR base when there is no previous head. Manual runs use the default branch.
Check both Git hashes in the build log. The workflow runs for changes to this
document, the benchmark script, tests or workflow.

To run locally, boot one **disposable** Android emulator without OpenDroid installed,
disable system animations to match CI and put adb on PATH. Use two trusted debug
APKs built with the same SDK and build options. Run from a scratch directory.

```sh
python3 /path/to/tools/benchmark_android.py /path/to/baseline.apk /path/to/candidate.apk
```

API 36 waits for at least 180 seconds of emulator uptime to limit early boot
effects. The harness runs four blocks in base, candidate, candidate, base order.
The previous-head empty-chat job uses `--reverse` to invert that order. Each
block starts with a fresh install, sets the debug onboarding flag, warms the app
once and performs three process-cold launches. Compare
the median of six launches per build. It checks that the chat screen appears
without entering personal data or granting microphone or accessibility access.
It removes each test installation after sampling and writes runtime-results.json.
The report contains only metrics and workload metadata, never the UI hierarchy.

Use `--history` to seed 12,000 synthetic session titles with one current chat
and no messages. The harness builds a new Room 11 database from the exported
schema and transfers it before first launch, refusing an existing database.
The warmup includes the upgrade. This isolates the cost of inactive chats
with the picker closed. It does not measure opening the menu or a long transcript.

- First frame is Activity Manager TotalTime. It can include splash rendering.
- Frame span is the interval from the first intended vsync to the last completed
  frame in the available gfxinfo buffer, sampled five seconds after launch returns.
  This interval overlaps first-frame time. It does not measure input readiness.
- Idle frames are the change in rendered frame count over three seconds.
- PSS is proportional set size in KiB from dumpsys meminfo. Shared pages, JIT
  compilation, host pressure and run order affect this value. Compare both
  installation blocks before attributing a difference to the build. Managed
  and native allocation columns, when present, are separate heap counters in
  KiB. They are not additive with PSS or evidence of a leak on their own.

The agent and MCP server resolve the same singleton action registry on first use.
Registration now fills the destination map directly, preserving group order.
Speech recognition checks availability when dictation starts. Opening chat no
longer initializes a recognizer. First use may pay initialization cost.

# diagnosticsLab source set

Kotlin under `java/io/jarvis/mobile/{agent,cell,hearing,lab,localbrain}` are
**symlinks** into `src/lab/java/...` so cognitive diagnostic code is not
duplicated. Do not replace the links with copies unless Lab and diagnostics
intentionally diverge.

# strata-android

**S**erver **T**elemetry, **R**untime & **A**I **T**hroughput **A**nalyzer — native Android (Kotlin + Jetpack Compose) companion to [`strata-tui`](https://github.com/aacero/strata-tui).

Real-time, foldable-first dashboard for monitoring one or many inference servers over **HTTPS** on your Tailnet — supporting **Strata**, **`llama.cpp` (`llama-server`)**, **`vLLM` / `SGLang`**, and **`Ollama`** with automatic backend detection and optional [`strata-gpu-agent`](https://github.com/aacero/strata-tui#optional-remote---gpu-agent-amd-strix-halo--intel-igpu--nvidia--macos--host-telemetry) hardware telemetry.

## Features

- **Foldable-first adaptive UI:** Dense multi-column grid when unfolded (modeled on `strata-tui`'s Fleet and Node layouts), clean scrollable cards when folded.
- **Multi-backend auto-detection:** Strata, `llama.cpp` (`/slots` + optional Prometheus `/metrics`), `vLLM`/`SGLang`, and `Ollama`.
- **HTTPS-only security:** Cleartext HTTP is disabled by default; Tailscale MagicDNS TLS certificates (`https://<host>.<tailnet>.ts.net`) are trusted out of the box via system CAs.
- **Encrypted tokens:** Optional Bearer tokens for inference servers and `gpu-agent` are encrypted with Android Keystore (`AES/GCM/NoPadding`).
- **Demo mode & TOML import:** Explore a simulated 4-node fleet immediately, or paste/import your existing `servers.toml` from `strata-tui`.
- **Battery-friendly polling:** Automatically pauses when backgrounded (`repeatOnLifecycle(STARTED)`).

## Tailnet HTTPS Setup (`tailscale serve`)

Enable MagicDNS and HTTPS Certificates once in the Tailscale admin console, then run on each monitored host:

```bash
# Inference server (keep it bound to 127.0.0.1!)
tailscale serve --bg --https=443 http://127.0.0.1:8081

# Optional strata-gpu-agent for AMD Strix Halo GTT / SCLK / host CPU/RAM/disk
tailscale serve --bg --https=8443 http://127.0.0.1:8089
```

Then add `https://<host>.<tailnet>.ts.net` (and optional `https://<host>.<tailnet>.ts.net:8443`) in **Settings**.

## Build & Test

```bash
export JAVA_HOME=/opt/android-studio/jbr   # or any JDK 17+ / 21+ / 25
./gradlew testDebugUnitTest assembleDebug
```

## License

[MIT](LICENSE)

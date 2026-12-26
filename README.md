<div align="center">
  <img src="docs/media/social-preview.png" alt="strata-android — tablet and foldable Android fleet monitor" width="100%">
</div>

# strata-android

**S**erver **T**elemetry, **R**untime & **A**I **T**hroughput **A**nalyzer — native Android (Kotlin + Jetpack Compose) companion to [`strata-tui`](https://github.com/aacero/strata-tui).

Real-time, tablet- and foldable-first dashboard for monitoring one or many inference servers over **HTTPS** on your Tailnet — supporting **Strata**, **`llama.cpp` (`llama-server`)**, **`vLLM` / `SGLang`**, and **`Ollama`** with automatic backend detection and optional [`strata-gpu-agent`](https://github.com/aacero/strata-tui#optional-remote---gpu-agent-amd-strix-halo--intel-igpu--nvidia--macos--host-telemetry) hardware telemetry.

**[Download Latest Signed APK → GitHub Releases](https://github.com/aacero/strata-android/releases/latest)**

[![Add to Obtainium](https://raw.githubusercontent.com/ImranR98/apps.obtainium.imranr.dev/main/assets/graphics/badge_obtainium.png)](https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%7B%22id%22%3A%22io.github.aacero.strata%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Faacero%2Fstrata-android%22%2C%22author%22%3A%22aacero%22%2C%22name%22%3A%22strata-android%22%7D)

*(Or in [Obtainium](https://github.com/ImranR98/Obtainium), tap **Add App** and paste `https://github.com/aacero/strata-android` to track releases and auto-update. Each release includes a `.sha256` checksum file alongside the signed APK.)*

---

## Screenshots

Captured in built-in **Demo mode** on a Samsung Galaxy Z Fold8 (unfolded, `2448×1848`):

| Fleet Overview | Fleet Live Activity |
| --- | --- |
| ![Fleet Overview](docs/media/screenshots/strata-fold8-01-fleet.png) | ![Fleet Live Activity](docs/media/screenshots/strata-fold8-02-fleet-activity.png) |

| Node Detail (`llama.cpp`) | Expanded Modal Chart |
| --- | --- |
| ![Node Detail](docs/media/screenshots/strata-fold8-03-llama-box.png) | ![Expanded Chart](docs/media/screenshots/strata-fold8-04-expanded-chart.png) |

| Per-Job Proxy Requests (`strata-job-proxy`) |
| --- |
| ![Proxy Requests](docs/media/screenshots/strata-fold8-05-llama-box-requests.png) |

---

## Features

- **Large-screen adaptive UI (tablets & foldables):** Dense multi-column Fleet table and Node 2×2 / 3-column grid on tablets and unfolded screens (`>= 600dp`), clean scrollable cards on phones and folded screens.
- **Multi-backend auto-detection:** Strata, `llama.cpp` (`/slots` + optional Prometheus `/metrics`), `vLLM`/`SGLang`, and `Ollama`.
- **Per-job proxy telemetry (`strata-job-proxy`):** Auto-detects `/_strata/jobs` (60s backoff on non-proxied backends) or polls an explicit `jobs_url` to display client machine/Tailscale hostname, `Tailscale-User-Login`, `User-Agent`, model, TTFT, decode `tok/s`, bytes in/out, and optional query previews across **Fleet Live Activity** (with start/stop windows and multi-slot durations), Node **Requests**, and the **Job Detail** sheet.
- **Live & expandable charts:** Aggregate **Fleet Decode** sparkline, 5 per-node sparklines, and tap-to-expand modal charts with gridlines and cur/avg/peak/min stats.
- **Home-screen Glance widget:** Resizable `#0D1117` fleet card showing online count, decode `tok/s`, peak GPU temp, total power, top nodes, and tap-to-refresh.
- **Offline & thermal alerts:** Optional `WorkManager` periodic checks (`15m`/`30m`/`60m`) with transition-only notifications (offline, recovery, overheat, cooldown hysteresis).
- **HTTPS-only security:** Cleartext HTTP is disabled; Tailscale MagicDNS TLS certificates (`https://<host>.<tailnet>.ts.net`) are trusted via system CAs.
- **Encrypted tokens:** Optional Bearer tokens for inference servers, `gpu-agent`, and `strata-job-proxy` are encrypted in Android Keystore (`AES/GCM/NoPadding`).
- **TOML import/export & Demo mode:** Paste or pick `servers.toml` from `strata-tui`, export backups (tokens omitted), or explore a simulated 4-node fleet immediately.
- **Battery-friendly & adaptive:** Foreground polling pauses when backgrounded (`repeatOnLifecycle(STARTED)`). Includes a monochrome adaptive launcher icon for Android 13+ themed home screens.

---

## Tailnet HTTPS Setup (`tailscale serve`)

Enable **MagicDNS** and **HTTPS Certificates** once in the Tailscale admin console, then expose each monitored service over HTTPS.

If `:443` is free, you can serve directly on `443` / `8443`. If `:443` is already used by another web UI (for example, OpenClaw), use **non-conflicting HTTPS ports** that mirror the local ports:

| Local Service | Command on Monitored Host | HTTPS URL |
| --- | --- | --- |
| Primary inference (`:8081`) | `tailscale serve --bg --https=8441 http://127.0.0.1:8081` | `https://<host>.<tailnet>.ts.net:8441` |
| Secondary inference (`:8082`) | `tailscale serve --bg --https=8442 http://127.0.0.1:8082` | `https://<host>.<tailnet>.ts.net:8442` |
| Ollama (`:11434`) | `tailscale serve --bg --https=8434 http://127.0.0.1:11434` | `https://<host>.<tailnet>.ts.net:8434` |
| `strata-job-proxy` (optional, e.g. `:8080`) | `tailscale serve --bg --https=8444 http://127.0.0.1:8080` | `https://<host>.<tailnet>.ts.net:8444` |
| `strata-gpu-agent` (`:8089`) | `tailscale serve --bg --https=8449 http://127.0.0.1:8089` | `https://<host>.<tailnet>.ts.net:8449` |

*(If a service binds only to the host's Tailscale IP instead of `127.0.0.1`, point `tailscale serve` at `http://<tailscale-ip>:<port>` instead — otherwise it returns HTTP 502.)*

---

## `servers.toml` Configuration

`strata-android` imports and exports the same `[[servers]]` TOML format as desktop `strata-tui` (see [`servers.example.toml`](servers.example.toml)):

```toml
interval = 1.0

[[servers]]
name = "strix-01"
url = "https://strix-01.tailnet.ts.net:8441"
backend = "auto" # auto | strata | llamacpp | vllm | ollama
gpu_agent = "https://strix-01.tailnet.ts.net:8449"

[[servers]]
name = "llama-box"
url = "https://llama-box.tailnet.ts.net:8441"
backend = "llamacpp"
gpu_agent = "https://llama-box.tailnet.ts.net:8449"
# jobs_url = "https://llama-box.tailnet.ts.net:8444" # optional if proxy isn't in front of `url`

[[servers]]
name = "llama-ollama"
url = "https://llama-box.tailnet.ts.net:8434"
backend = "ollama"
gpu_agent = "https://llama-box.tailnet.ts.net:8449"

[[servers]]
name = "rtx-box"
url = "https://rtx-box.tailnet.ts.net:8441"
backend = "strata"
# Omit gpu_agent when monitoring purely via the engine's HTTP API.
```

### Notes on Importing, Exporting & Secrets
- **Import:** Open **Settings → Import**, then paste your TOML text or choose a `.toml` file.
- **Export / Backup:** Open **Settings → Export** to copy the TOML or save `servers.toml` to a file.
- **HTTPS-only:** Any `http://` URLs from a desktop `servers.toml` trigger an import warning — update them to your `https://<host>.<tailnet>.ts.net:<port>` `tailscale serve` URLs.
- **Bearer tokens:** Desktop fields (`api_key_env`, `api_key_file`, `gpu_agent_token_env`, `jobs_token_env`, `jobs_token_file`) are ignored during import and omitted during export. If a server, `gpu-agent`, or `strata-job-proxy` requires a Bearer token, enter it in **Settings → Edit Server**, where it is stored encrypted in Android Keystore.
- **Per-job proxy telemetry:** If you run [`strata-job-proxy`](https://github.com/aacero/strata-tui) in front of a backend, `strata-android` auto-detects `/_strata/jobs` (or polls an explicit `jobs_url`). Query previews are only shown when the proxy is started with `--capture-prompts` (off by default).
- **Intel iGPU hosts:** With the latest `strata-gpu-agent`, Intel `i915`/`Xe` hosts report frequency, core temperature, and RC6-based `gpu_busy_pct` (memory is shared with System RAM). Package `power_w` is also picked up automatically if `/sys/class/powercap/intel-rapl:0/energy_uj` is made readable.

---

## Build & Test

```bash
export JAVA_HOME=/opt/android-studio/jbr   # or any JDK 17+ / 21+ / 25
./gradlew testDebugUnitTest assembleDebug lintDebug
```

To build a **signed release APK**, configure signing credentials via `~/.config/strata-android/keystore.properties` (or `STRATA_STORE_FILE`, `STRATA_STORE_PASSWORD`, `STRATA_KEY_ALIAS`, `STRATA_KEY_PASSWORD` env vars):

```bash
./gradlew assembleRelease
```

---

## License

[MIT](LICENSE)

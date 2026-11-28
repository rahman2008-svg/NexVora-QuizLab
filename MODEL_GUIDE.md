# Model guide

## Runtime and format
The app uses **LiteRT‑LM** (Google AI Edge). It loads `.litertlm` bundles only. At download and import time the file is opened with LiteRT‑LM's `ModelInfo` and must be recognised as an LLM; otherwise it is rejected with an explanation. GGUF/GGML/TFLite files are not interchangeable and are never renamed to pass.

## Catalog (`app/src/main/assets/model_catalog.json`)
Derived from the `model_allowlists/1_0_23.json` file shipped in the Gallery source ZIP (chat‑capable entries). File names, byte sizes, pinned Hugging Face commit hashes, token limits and documented RAM minimums are the upstream values. Download URLs have the form `https://huggingface.co/<repo>/resolve/<commit>/<file>?download=true`.

Entries: Gemma‑4‑E2B‑it, Gemma‑4‑E4B‑it, Gemma‑3n‑E2B‑it, Gemma‑3n‑E4B‑it, Gemma3‑1B‑IT, Qwen2.5‑1.5B‑Instruct, DeepSeek‑R1‑Distill‑Qwen‑1.5B.

**Not re‑verified online.** The sandbox that produced this project had no network, so the URLs were not fetched. Licenses (Gemma Terms of Use, Apache‑2.0, MIT) are the licenses of the upstream model families and should be confirmed on each model page (the app links to it).

## Checksums
Upstream publishes no SHA‑256, so `sha256` is `null`. For Hugging Face LFS files the server sends the file's SHA‑256 in `X-Linked-ETag`; the downloader verifies against it when present and says so in the model's details. File size is always verified. Add a `sha256` to a catalog entry to enforce a fixed checksum.

## Gated models
Gemma models require accepting a license on Hugging Face. Add a read token in Settings → Hugging Face access token. The token is sent only to `huggingface.co` hosts, never to CDN redirect targets. Without it the app reports "needs access token" instead of failing silently.

## Languages
The catalog documents no per‑language support, so the app does not claim any. Use **Test model** to judge Bangla output.

## Recommendations and compatibility
Checked against: Android API ≥ 31, `arm64-v8a`, free storage (model size + 10%), and RAM versus the documented minimum (shown as a warning, not a block). Tiers: < 1 GB lightweight, 1–3 GB balanced, > 3 GB advanced.

## Import
Settings or Model Center → Import model file → pick a `.litertlm`. The file is copied to private storage, validated by the runtime and only then registered.

## Execution backend
CPU is the default and is used even when a catalog entry lists `gpu` first. GPU is opt-in (Settings) and only offered when `libOpenCL.so` exists. LiteRT-LM 0.18.1 has no GPU capability query and no verified CPU thread option, so neither is invented. Catalog metadata says DeepSeek-R1-Distill-Qwen-1.5B supports CPU; real-device behaviour and speed are unverified. CPU is slower than GPU.

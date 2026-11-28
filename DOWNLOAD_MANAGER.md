# Download manager

- **Engine** (`downloader/DownloadEngine.kt`): `HttpURLConnection`, 64 KB streaming into `<id>.part`; never buffers the file in RAM.
- **Resume**: sends `Range: bytes=N-`; accepts only `206` with a `Content-Range` starting at N and a matching total, otherwise discards the partial file. A `200` response (Range ignored) restarts from zero.
- **Redirects** are followed manually; the auth token goes only to `huggingface.co` hosts.
- **Verification**: exact size; SHA‑256 vs catalog checksum or the host's `X-Linked-ETag`; then atomic rename into `files/models/<id>/`; then runtime validation before the model is registered. Failures delete the corrupt file.
- **Errors**: network, storage full (checked up front and on write), 401/403 (token vs license), HTTP, size/checksum mismatch, changed server file, invalid model.
- **Manager** (`DownloadManager.kt`): one active download, others queued; duplicate starts ignored; state (phase, bytes, error) persisted in Room; after a process death an interrupted download returns as **Paused** and resumes from its `.part` file.
- **Background**: a foreground service (`dataSync`) shows progress while downloading. It is not auto‑restarted after the system kills the app; resume is manual.
- **Cancel** removes the partial file and the saved state.
- **Metered data**: a confirmation dialog appears when not on an unmetered network.

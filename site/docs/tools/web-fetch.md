---
icon: lucide/globe
---

# `web-fetch`

Fetch content from a URL.

**Category:** [Read-only](index.md#read-only-tools)

## Parameters

`url` *(required)*
:   The URL to fetch. Must start with `http://` or `https://`.

`format` *(optional)*
:   Output format. Default: `markdown`.

    | Value | Description |
    |-------|-------------|
    | `markdown` | Converts HTML to Markdown (scripts, styles, and iframes stripped) |
    | `html` | Raw HTML |
    | `text` | Plain text with all markup stripped |

`timeout` *(optional)*
:   Request timeout in seconds. Range: 1–120. Default: `30`.

## Output

The fetched content in the requested format. The content is truncated to about 128 KB (≈32K tokens) by default and a note is appended; the cap is configurable via [`toolLimits.webFetchMaxBytes`](../reference/options.md#toollimits) in `knosh.json`.

## Limitations

- Images are not supported and return an error.
- Returned content cap: ~128 KB / 131072 bytes by default (≈32K tokens), configurable via `toolLimits.webFetchMaxBytes`. A separate internal 5 MB limit bounds the raw download.
- Timeout range: 1–120 seconds.

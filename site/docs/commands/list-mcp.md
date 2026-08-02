---
icon: lucide/list
---

# `knosh list-mcp`

List all MCP servers configured under `mcp` in `knosh.json`.

## Synopsis

```sh
knosh list-mcp
```

## Description

`list-mcp` prints every MCP server configured under the [`mcp`](../reference/options.md#mcp) key in `knosh.json`, including disabled ones. It is useful for verifying that a server's `command` or `commandLine` resolved the way you expect.

This command only inspects configuration — it does not start, connect to, or otherwise contact any of the listed servers.

## Output

The output includes an entry for each configured server, sorted by name:

```
## my-server
- command: bun x my-mcp
- type: local
- environment: 2 variable(s)
- timeout: 30s

## another-server (disabled)
- command: node ./server.js
- type: local
- environment: 0 variable(s)
```

- A server annotated `(disabled)` has `enabled: false` in its config; it is listed, not hidden.
- `environment` shows only the **count** of configured environment variables — never their names or values, since they commonly hold secrets.
- The `timeout` line appears only when the server sets a `timeout`.

!!! tip
    If no servers are configured, `list-mcp` prints `No MCP servers configured.`

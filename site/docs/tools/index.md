---
icon: lucide/wrench
---

# Tools

Tools are the actions an agent can take during a run. Knosh provides twelve built-in tools covering filesystem navigation, file reading and writing, and web access.

## Read-only tools

These tools never create, modify, or delete content. They are the only tools available to the [`kdocs`](../commands/kdocs.md) command.

| Tool | Description |
|------|-------------|
| [`file-info`](file-info.md) | Metadata for files and directories (size, timestamps, permissions) |
| [`get-working-directory`](get-working-directory.md) | The current working directory |
| [`glob`](glob.md) | Find files by name or pattern |
| [`grep`](grep.md) | Search file contents with a regex |
| [`list-directory-tree`](list-directory-tree.md) | Directory tree as an indented listing |
| [`text-read`](text-read.md) | Read a text file or directory listing |
| [`web-fetch`](web-fetch.md) | Fetch a URL as Markdown, HTML, or plain text |

## Write-capable tools

These tools create, modify, or delete content on the filesystem.

| Tool | Description |
|------|-------------|
| [`create-directory`](create-directory.md) | Create one or more directories |
| [`delete-file`](delete-file.md) | Delete one or more files |
| [`move-content`](move-content.md) | Move or rename a file or directory |
| [`text-edit`](text-edit.md) | Replace text in an existing file |
| [`text-write`](text-write.md) | Write or overwrite a file |

## MCP tools

Tools from connected [MCP servers](../reference/options.md#mcp) are also offered to the agent, each namespaced as `<serverHandle>_<toolName>` so they never collide with a built-in. This namespacing is the same whether the server is local (spawned over stdio) or remote (connected over Streamable HTTP) — a tool's offered name never reveals which transport its server used. They are not listed here or by [`list-tools`](../commands/list-tools.md), which cover built-ins only — use [`list-mcp`](../commands/list-mcp.md) to see a server's configuration, and the `<serverHandle>_<toolName>` convention to work out the name an MCP tool is offered under.

## Tool permissions

Each agent can restrict which tools it uses and which paths those tools may access. See the [`permission` section of the agent configuration reference](../reference/agents.md#permission) for details. This permission model applies to built-in tools only — see [`agents.md`'s `mcp` section](../reference/agents.md#mcp) for how MCP tools are gated.

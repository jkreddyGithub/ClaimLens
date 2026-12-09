"""Synchronous MCP client bridge + core-port adapters over MCP.

The LangGraph nodes are synchronous, while the MCP client is async, so
the client runs its event loop on a dedicated thread and exposes plain
blocking calls. The adapters implement the claimlens_core ports
(PolicyStore, ClaimHistory, RagPort) entirely through MCP tool calls —
the agent never touches the stores directly.
"""

from __future__ import annotations

import asyncio
import json
import os
import sys
import threading
from contextlib import AsyncExitStack
from pathlib import Path
from typing import Any

from mcp import ClientSession, StdioServerParameters
from mcp.client.stdio import stdio_client

from claimlens_core import HistoryEntry, Passage, Policy

PROJECT_ROOT = Path(__file__).resolve().parents[1]


class McpToolClient:
    def __init__(self, params: StdioServerParameters) -> None:
        self._params = params
        self._loop = asyncio.new_event_loop()
        self._thread = threading.Thread(target=self._run_loop, daemon=True)
        self._stack = AsyncExitStack()
        self._session: ClientSession | None = None
        self._ready = threading.Event()
        self._start_error: BaseException | None = None

    # -- lifecycle -----------------------------------------------------
    def _run_loop(self) -> None:
        self._loop.run_until_complete(self._bootstrap())
        self._loop.run_forever()

    async def _bootstrap(self) -> None:
        try:
            read, write = await self._stack.enter_async_context(
                stdio_client(self._params)
            )
            self._session = await self._stack.enter_async_context(
                ClientSession(read, write)
            )
            await self._session.initialize()
        except BaseException as exc:  # surfaced to the caller in start()
            self._start_error = exc
        finally:
            self._ready.set()

    def start(self, timeout: float = 240.0) -> "McpToolClient":
        self._thread.start()
        if not self._ready.wait(timeout):
            raise TimeoutError("MCP server did not start in time")
        if self._start_error is not None:
            raise RuntimeError(f"MCP server failed to start: {self._start_error}")
        return self

    def close(self) -> None:
        if self._session is None:
            return
        future = asyncio.run_coroutine_threadsafe(self._stack.aclose(), self._loop)
        try:
            future.result(timeout=30)
        except Exception:
            pass
        self._loop.call_soon_threadsafe(self._loop.stop)
        self._thread.join(timeout=10)
        self._session = None

    def __enter__(self) -> "McpToolClient":
        return self.start()

    def __exit__(self, *exc: object) -> None:
        self.close()

    # -- calls ----------------------------------------------------------
    def _await(self, coro: Any, timeout: float = 120.0) -> Any:
        future = asyncio.run_coroutine_threadsafe(coro, self._loop)
        return future.result(timeout=timeout)

    def list_tools(self) -> list[str]:
        result = self._await(self._session.list_tools())  # type: ignore[union-attr]
        return [tool.name for tool in result.tools]

    def call(self, tool: str, arguments: dict[str, Any]) -> dict[str, Any]:
        result = self._await(
            self._session.call_tool(tool, arguments)  # type: ignore[union-attr]
        )
        if result.is_error:
            text = "".join(c.text for c in result.content if c.type == "text")
            raise RuntimeError(f"MCP tool {tool} failed: {text}")
        if result.structured_content:
            return dict(result.structured_content)
        text = "".join(c.text for c in result.content if c.type == "text")
        return json.loads(text)


def default_client() -> McpToolClient:
    """Client for the bundled ClaimLens MCP server (subprocess, stdio)."""
    env = dict(os.environ)
    env["PYTHONPATH"] = str(PROJECT_ROOT) + os.pathsep + env.get("PYTHONPATH", "")
    params = StdioServerParameters(
        command=sys.executable,
        args=["-m", "claimlens_mcp.server"],
        env=env,
        cwd=str(PROJECT_ROOT),
    )
    return McpToolClient(params)


# -- Core-port adapters over MCP ---------------------------------------


class McpPolicyStore:
    def __init__(self, client: McpToolClient) -> None:
        self._client = client

    def get_policy(self, policy_number: str) -> Policy | None:
        data = self._client.call("policy_lookup", {"policy_number": policy_number})
        if not data.get("found"):
            return None
        return Policy(**data)


class McpClaimHistory:
    def __init__(self, client: McpToolClient) -> None:
        self._client = client

    def history_for(self, policy_number: str) -> list[HistoryEntry]:
        data = self._client.call("claim_history", {"policy_number": policy_number})
        return [HistoryEntry(**h) for h in data.get("history", [])]


class McpRagPort:
    def __init__(self, client: McpToolClient) -> None:
        self._client = client

    def retrieve(self, query: str, k: int = 3) -> list[Passage]:
        data = self._client.call(
            "coverage_guide_search", {"query": query, "k": k}
        )
        return [Passage(**p) for p in data.get("passages", [])]

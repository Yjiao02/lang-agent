#!/usr/bin/env python3
"""
Google Scholar sidecar for the literature KG.

Wraps the open-source project `scholarly` (https://github.com/scholarly-python-package/scholarly)
behind a tiny HTTP interface so the Java app never depends on Python.

Run:
    python -m venv .venv
    .venv/Scripts/pip install scholarly        # Windows
    .venv/bin/pip install scholarly            # macOS / Linux
    .venv/Scripts/python scholar_service.py --port 8099

Endpoints:
    GET /health
    GET /scholar/search?q=<query>&limit=6

Notes:
- Google Scholar has no official API. This process scrapes it and can be
  rate-limited or blocked; failures return an empty result list rather than
  raising, so the Java side degrades to OpenAlex/Crossref.
- Run it only where scholar.google.com is reachable (many corporate networks
  rewrite DNS for google.com).
- Keep `limit` small (<= 10) and avoid looping over many queries.
"""

import argparse
import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

try:
    from scholarly import scholarly
    # Cap the per-request network timeout; Scholar is unreachable on many
    # networks and a long hang would block the Java caller.
    if hasattr(scholarly, "set_timeout"):
        scholarly.set_timeout(5)
except Exception as exc:  # pragma: no cover - startup guard
    scholarly = None
    IMPORT_ERROR = str(exc)


def search(query: str, limit: int):
    if scholarly is None:
        return [], f"scholarly not installed: {IMPORT_ERROR}"
    results = []
    try:
        for index, publication in enumerate(scholarly.search_pubs(query)):
            if index >= limit:
                break
            bib = publication.get("bib", {}) or {}
            authors = bib.get("author")
            if isinstance(authors, str):
                authors = [a.strip() for a in authors.split(" and ")]
            results.append({
                "title": bib.get("title", ""),
                "year": bib.get("pub_year"),
                "venue": bib.get("venue", ""),
                "authors": authors or [],
                "citedBy": publication.get("num_citations"),
                "url": publication.get("pub_url", ""),
                "abstract": bib.get("abstract", ""),
            })
        return results, None
    except Exception as exc:
        return results, f"{type(exc).__name__}: {exc}"


class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        parsed = urlparse(self.path)
        if parsed.path == "/health":
            self._json({"ok": scholarly is not None})
            return
        if parsed.path != "/scholar/search":
            self._json({"error": "not found"}, status=404)
            return

        params = parse_qs(parsed.query)
        query = (params.get("q") or [""])[0].strip()
        try:
            limit = min(int((params.get("limit") or ["6"])[0]), 10)
        except ValueError:
            limit = 6
        if not query:
            self._json({"results": [], "error": "missing q"})
            return

        results, error = search(query, limit)
        self._json({"results": results, "error": error})

    def _json(self, payload, status=200):
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, fmt, *args):
        pass


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--port", type=int, default=8099)
    args = parser.parse_args()
    print(f"scholar sidecar listening on :{args.port} (scholarly loaded: {scholarly is not None})")
    ThreadingHTTPServer(("127.0.0.1", args.port), Handler).serve_forever()

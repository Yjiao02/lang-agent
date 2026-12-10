# Scholar sidecar

Wraps the open-source project [`scholarly`](https://github.com/scholarly-python-package/scholarly)
so the Java app can query Google Scholar without embedding a scraper.

## Why it is off by default

- Google Scholar has **no official API**; `scholarly` scrapes the HTML page.
- Many networks (including the one this repo was developed on) rewrite DNS for
  `google.com`, so `scholar.google.com` is unreachable. The Java app degrades to
  OpenAlex + Crossref in that case.
- Scraping may violate Google's Terms of Service; use it only for your own
  low-volume research, keep `limit` small, and do not run bulk crawls.

## Run

```bash
cd chem-service
python -m venv .venv
.venv/Scripts/pip install scholarly      # Windows
.venv/bin/pip install scholarly          # macOS / Linux
.venv/Scripts/python scholar_service.py --port 8099
```

Health check:

```bash
curl http://localhost:8099/health
# {"ok": true}
```

## Enable in the Java app

`application.yml`:

```yaml
kg:
  scholar-enabled: true
  scholar-url: http://localhost:8099
```

The `ScholarClient` bean is created only when `kg.scholar-enabled=true`.
`SolveService` then queries OpenAlex, Crossref and Scholar, de-duplicates by DOI,
and labels each result with its source.

## Limits

- One solve request triggers at most one Scholar query (`limit` capped at 10).
- Results are cached under `data/kg/scholar/`; failures are not cached.
- If Scholar blocks the request, the endpoint returns `{"results": [], "error": ...}`
  and the Java side silently falls back.

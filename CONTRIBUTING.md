# Contributing

Thanks for taking the time to contribute!

## Before you start

For feature requests or anything with more than one obvious design, open an
issue first so we can agree on the direction before you invest in a PR.

## Development setup

```sh
python3 -m venv .venv && .venv/bin/pip install -e '.[dev]'
.venv/bin/pytest
```

The web page under `wol_agent/static/` is plain HTML, CSS and JavaScript with
no build step; run the agent with `wol-agent --config config.example.yaml`
(fill in a token first) and edit away.

## Ground rules

- Keep the core small and dependency-light. The agent has four runtime
  dependencies; a PR that adds a fifth needs a strong reason.
- Every behavior change to the API, the config file, or the setup guide should
  come with tests or doc updates in the same PR.
- The injected `waker` / `shutdowner` / `probe` arguments of `create_app()` are
  the seams used for testing; extend those rather than monkeypatching internals.
- Run `pytest` and make sure it passes before requesting review.

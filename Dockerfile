FROM python:3.12-slim

RUN apt-get update \
    && apt-get install -y --no-install-recommends openssh-client \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY pyproject.toml ./
COPY wol_agent ./wol_agent
RUN pip install --no-cache-dir .

ENV WOL_AGENT_CONFIG=/config/config.yaml \
    HOST=127.0.0.1 \
    PORT=8787

CMD ["sh", "-c", "exec uvicorn --factory wol_agent.main:app --host \"$HOST\" --port \"$PORT\""]

FROM python:3.11-slim

# LightGBM's OpenMP runtime
RUN apt-get update && apt-get install -y --no-install-recommends libgomp1 \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /srv
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY quantedge_ml/ quantedge_ml/
COPY app/ app/
COPY artifacts/ artifacts/

RUN useradd --system --uid 10001 ml && chown -R ml /srv
USER ml

EXPOSE 8001
CMD ["sh", "-c", "uvicorn app.main:app --host 0.0.0.0 --port ${PORT:-8001}"]

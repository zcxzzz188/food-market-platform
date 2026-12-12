FROM python:3.12-slim-bookworm

ENV PYTHONUNBUFFERED=1 \
    PYTHONDONTWRITEBYTECODE=1 \
    AI_ALLOW_LOCAL_FILES=false \
    AI_WARMUP_ON_STARTUP=true

RUN apt-get update \
    && apt-get install -y --no-install-recommends libgomp1 libglib2.0-0 libgl1 \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app/ai-service
COPY requirements.txt ./
RUN pip install --no-cache-dir -r requirements.txt
COPY main.py ./
COPY test/ ./test/

EXPOSE 18081
CMD ["python", "-m", "uvicorn", "main:app", "--host", "0.0.0.0", "--port", "18081"]

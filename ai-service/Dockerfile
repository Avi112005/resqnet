# ResQNet AI service (Flask + scikit-learn). Build:  docker build -t resqnet-ai .
FROM python:3.11-slim
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY . .
# the trained model (v1) ships with the code; train it only if it is missing
RUN test -f model/priority_model.pkl || python model/train_priority_model.py
ENV PORT=5000
EXPOSE 5000
# one worker: the active model is kept in memory; threads serve requests in parallel.
# --preload loads the app in the main process, so a start-up error (e.g. missing AI_SERVICE_TOKEN) stops the container.
CMD ["sh", "-c", "exec gunicorn --preload --bind 0.0.0.0:${PORT} --workers 1 --threads 4 --timeout 300 app:app"]

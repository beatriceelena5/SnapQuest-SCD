# Compile with the installed Flutter SDK first: flutter build web --release.
# No generated Flutter files or SDK are fabricated by this Dockerfile.
FROM nginx:1.30.0-alpine
COPY nginx/default.conf /etc/nginx/conf.d/default.conf
COPY build/web/ /usr/share/nginx/html/
EXPOSE 80
HEALTHCHECK --interval=15s --timeout=5s --start-period=10s --retries=3 \
    CMD wget -q -O /dev/null http://127.0.0.1/index.html || exit 1

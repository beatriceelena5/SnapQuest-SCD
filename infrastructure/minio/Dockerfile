FROM ubuntu:22.04
ARG TARGETARCH
ARG MINIO_RELEASE=RELEASE.2025-09-07T16-13-09Z

RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 snapquest \
    && useradd --uid 10001 --gid snapquest --no-create-home snapquest \
    && mkdir /data \
    && chown 10001:10001 /data

# Checksums published with the official GitHub release. Reject other platforms.
RUN case "$TARGETARCH" in \
        arm64) checksum=5c83cd2cf151717ba0243f73e1c7802ff36e272b67144bdd7f1f7d684fd6f03d ;; \
        amd64) checksum=7c5bd8512c6e966455b1d198209358b2d191c77a83ab377c4073281065fb855f ;; \
        *) printf 'Unsupported architecture: %s\n' "$TARGETARCH" >&2; exit 1 ;; \
    esac \
    && curl --fail --silent --show-error --location --retry 3 \
        "https://github.com/minio/minio/releases/download/${MINIO_RELEASE}/minio.linux-${TARGETARCH}.${MINIO_RELEASE}" \
        --output /usr/local/bin/minio \
    && printf '%s  /usr/local/bin/minio\n' "$checksum" | sha256sum --check --status \
    && chmod 755 /usr/local/bin/minio

COPY --chmod=755 start.sh /usr/local/bin/snapquest-minio
USER 10001:10001
EXPOSE 9000 9001
ENTRYPOINT ["/usr/local/bin/snapquest-minio"]
CMD ["server", "/data", "--console-address", ":9001"]

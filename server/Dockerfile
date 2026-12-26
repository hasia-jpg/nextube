# Build from the server/ folder:  docker build -t nextube-server server
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package

FROM eclipse-temurin:21-jre
RUN apt-get update \
 && apt-get install -y --no-install-recommends python3 ffmpeg tesseract-ocr curl unzip ca-certificates \
 && rm -rf /var/lib/apt/lists/*

# Downloads from GitHub. HTTP/1.1 and retries are on purpose: curl exit code 92 ("HTTP/2 stream not closed
# cleanly") is common through Docker Desktop, VPNs and some proxies, and a retry usually gets through.
ARG CURL_OPTS="-fsSL --http1.1 --retry 5 --retry-all-errors --retry-delay 3 --connect-timeout 20"

# yt-dlp: the release file is a Python script. YouTube changes often, so rebuild the image to update it.
# Build with --build-arg YTDLP_VERSION=2026.01.01 to pin a version (for example to roll back a bad release).
ARG YTDLP_VERSION=latest
RUN if [ "$YTDLP_VERSION" = "latest" ]; then url=https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp; \
    else url="https://github.com/yt-dlp/yt-dlp/releases/download/${YTDLP_VERSION}/yt-dlp"; fi \
 && curl $CURL_OPTS "$url" -o /usr/local/bin/yt-dlp \
 && chmod a+rx /usr/local/bin/yt-dlp

# Deno: yt-dlp needs a JavaScript runtime to read YouTube.
RUN curl $CURL_OPTS "https://github.com/denoland/deno/releases/latest/download/deno-$(uname -m)-unknown-linux-gnu.zip" -o /tmp/deno.zip \
 && unzip -q /tmp/deno.zip -d /usr/local/bin \
 && rm /tmp/deno.zip \
 && chmod a+rx /usr/local/bin/deno

# Fail the build now, not at the first download, if a tool did not install.
RUN yt-dlp --version && ffmpeg -version | head -n 1 && deno --version | head -n 1 \
 && tesseract --version | head -n 1

RUN useradd --system --create-home --uid 10001 nextube \
 && mkdir -p /data \
 && chown nextube /data
USER nextube
WORKDIR /app
COPY --from=build /build/target/*.jar app.jar

# Finished files, and each visitor's cookies.txt while it is kept, live in /data. Nothing there needs to survive a
# restart (jobs live in memory, so old results cannot be reached anyway); a volume only keeps the disk usage
# visible to the host. Run the container with --init so stray child processes are reaped.
# A UTF-8 locale is required: video titles contain emoji and non-Latin text, and Java names files by the locale.
# OMP_THREAD_LIMIT: Tesseract is not faster with more threads, it only keeps every core busy.
ENV NEXTUBE_DATA_DIR=/data \
    LANG=C.UTF-8 \
    LC_ALL=C.UTF-8 \
    OMP_THREAD_LIMIT=1 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
VOLUME /data
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=40s \
  CMD curl -fsS "http://localhost:${PORT:-8080}/actuator/health" || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

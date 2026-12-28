# ─── Stage 1: Build ───────────────────────────────────────────────────────────
FROM docker.io/library/ibm-semeru-runtimes:open-25-jdk AS builder

USER root
WORKDIR /app

# Copy gradle wrapper and build scripts first for layer caching
COPY --chmod=755 gradlew ./
COPY gradle/ gradle/
COPY build.gradle.kts settings.gradle.kts ./

# Resolve dependencies (cached if build files unchanged)
RUN ./gradlew dependencies --no-daemon -q 2>/dev/null || true

# Copy source and build fat JAR (skip tests — run them in CI)
COPY src/ src/
RUN ./gradlew bootJar --no-daemon -x test

# ─── Stage 2: Run ─────────────────────────────────────────────────────────────
FROM docker.io/library/ibm-semeru-runtimes:open-25-jre-noble AS runner

RUN useradd --system --no-create-home --shell /usr/sbin/nologin app
WORKDIR /app

COPY --from=builder /app/build/libs/*.jar app.jar

USER app
EXPOSE 7666

HEALTHCHECK --interval=30s --timeout=3s --start-period=40s --retries=3 \
  CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/7666 && printf "GET /health HTTP/1.0\r\n\r\n" >&3 && head -n1 <&3 | grep -q " 200 "' || exit 1

ENTRYPOINT ["java", "-Djdk.trackAllThreads=true", "-jar", "app.jar"]

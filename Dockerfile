# 멀티스테이지 앱 이미지(Phase 18).
#  build 스테이지: JDK 21로 bootJar만 빌드(프론트·테스트 제외 — Caddy가 프론트 서빙, 테스트는 CI에서).
#  run   스테이지: JRE 21 런타임에서 비루트(appuser)로 실행.
# 시크릿은 이미지 레이어에 굽지 않는다 — LOSTARK_API_KEY / ADMIN_API_SECRET / DB·Redis 비번은
# 런타임 env(.env.prod → docker-compose)로만 주입한다(DEPLOY-04).
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY gradlew build.gradle settings.gradle ./
COPY gradle ./gradle
COPY src ./src
RUN chmod +x gradlew && ./gradlew --no-daemon clean bootJar -x test

FROM eclipse-temurin:21-jre
# 비루트 런타임 — 컨테이너 탈출 시 권한 최소화.
RUN useradd -r -u 1001 appuser
WORKDIR /app
COPY --from=build /app/build/libs/*.jar app.jar
USER appuser
EXPOSE 8080
# 힙 상한 = 컨테이너 메모리의 60%(768MB면 약 460MB). 나머지는 메타스페이스·스레드·코드 캐시 몫이다. 힙을 더 크게
# 잡으면 힙이 찼을 때 합계가 상한을 넘어 커널이 컨테이너를 강제 종료할 수 있다.
ENV JAVA_OPTS="-XX:MaxRAMPercentage=60"
# exec가 없으면 종료 신호를 sh가 받고 java에는 전달하지 않아, 도커가 10초를 기다렸다가 강제로 끈다.
ENTRYPOINT ["sh","-c","exec java $JAVA_OPTS -jar app.jar"]

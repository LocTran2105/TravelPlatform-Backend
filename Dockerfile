# syntax=docker/dockerfile:1
# Image backend: build bang Maven roi chay tren JRE 17 gon nhe.
#   docker build -t travelplatform-backend .
# Test khong chay o day (da chay trong CI / tren may): build nhanh va it RAM hon.

FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
# Tai thu vien truoc (lop cache rieng): chi sua code thi khong tai lai
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q dependency:go-offline -DexcludeArtifactIds=lombok || true
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -DskipTests package \
    && cp target/*.jar /app.jar

FROM eclipse-temurin:17-jre-alpine
ENV TZ=Asia/Ho_Chi_Minh \
    SPRING_PROFILES_ACTIVE=prod \
    JAVA_OPTS="-Xms192m -Xmx448m -XX:MaxMetaspaceSize=192m -XX:+UseSerialGC -Xss512k"
RUN apk add --no-cache tzdata wget \
    && addgroup -S app && adduser -S app -G app
WORKDIR /app
COPY --from=build /app.jar app.jar
USER app
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=120s --retries=3 \
    CMD wget -qO- http://127.0.0.1:8080/actuator/health | grep -q '"UP"' || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]

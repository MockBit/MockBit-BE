# MockBit 백엔드 이미지.
#
# jar는 이미지 밖에서 먼저 만든다 (GitHub 워크플로, 또는 로컬에서 ./gradlew bootJar).
#   docker build -t mockbit-be .
#
# 설정값(DB 주소, 비밀번호 등)은 이미지에 넣지 않고, 컨테이너를 띄울 때 환경 변수로 준다.
# (src/main/resources/docker/docker-compose.be.yaml)

# 1단계: jar를 층으로 푼다. 라이브러리와 우리 코드가 다른 층이 되어, 코드만 바뀐 배포에서는 작은 층만 새로 받는다.
# 빌드하는 기계의 아키텍처로 돌리므로, 다른 아키텍처용 이미지를 만들 때도 에뮬레이션이 필요 없다.
FROM --platform=$BUILDPLATFORM eclipse-temurin:21-jre AS layers
WORKDIR /layers
ARG JAR_FILE=build/libs/*-SNAPSHOT.jar
COPY ${JAR_FILE} app.jar
RUN java -Djarmode=layertools -jar app.jar extract && mkdir uploads

# 2단계: 실행 이미지. COPY만 쓴다 (위와 같은 이유).
FROM eclipse-temurin:21-jre
WORKDIR /app
# 자주 바뀌지 않는 층부터 복사한다.
COPY --from=layers --chown=10001:10001 /layers/dependencies/ ./
COPY --from=layers --chown=10001:10001 /layers/spring-boot-loader/ ./
COPY --from=layers --chown=10001:10001 /layers/snapshot-dependencies/ ./
COPY --from=layers --chown=10001:10001 /layers/application/ ./
# 프로필 사진과 글 사진을 두는 폴더. 볼륨을 붙이면 이 소유자가 그대로 넘어가 쓸 수 있다.
COPY --from=layers --chown=10001:10001 /layers/uploads/ ./uploads/

# root가 아닌 사용자로 실행한다.
USER 10001:10001
EXPOSE 8080
# 힙은 컨테이너 메모리 한도의 75%까지 쓴다.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "org.springframework.boot.loader.launch.JarLauncher"]

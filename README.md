# SKUad ERP Procurement

공급사 관리, 본사 구매 주문(PO), 본사 창고 입고를 담당하는 독립 백엔드 서비스입니다. 프로젝트 이름은 `procurement-service`, 기본 패키지는 `com.skuad.procurement`입니다.

## 기술 구성

Java 17, Spring Boot 4.2.0, Gradle(Groovy), YAML, 실행 가능한 JAR를 사용합니다. 공통 의존성은 Spring Web·Security, OAuth2 Resource Server·Client, Spring Data JPA, Validation, PostgreSQL, Flyway, Actuator, Lombok입니다.

## 로컬 실행

Java 17을 설치한 뒤 프로젝트 폴더에서 실행합니다. IntelliJ에서는 Gradle JVM도 17로 선택합니다.

```bash
./gradlew bootRun
```

기본 설정은 PostgreSQL 없이 시작합니다. [상태 점검](http://localhost:8084/actuator/health)에서 `UP`을 확인합니다. 실행 포트는 `SERVER_PORT`로 변경할 수 있습니다.

## PostgreSQL 연결

PostgreSQL에 서비스용 데이터베이스를 만든 뒤 구매 주문 초안 저장까지 테스트하려면 `postgres,service-auth`를 사용합니다. `service-auth`에서 사용할 토큰 발급 주소와 Item·Inventory 주소는 각 서비스가 개발 PC에 공개한 포트에 맞춥니다. 아래는 User/Auth `18081`, Item `18082`, Inventory `18083`을 사용한 예시입니다.

```bash
SPRING_PROFILES_ACTIVE=postgres,service-auth \
DB_URL=jdbc:postgresql://localhost:5432/procurement_db \
DB_USERNAME=postgres \
DB_PASSWORD='<로컬 DB 비밀번호>' \
AUTH_ISSUER_URI=http://user-auth:8080 \
AUTH_JWKS_URI=http://127.0.0.1:18081/oauth2/jwks \
AUTH_TOKEN_URI=http://127.0.0.1:18081/internal/oauth2/token \
PROCUREMENT_CLIENT_ID=procurement \
PROCUREMENT_CLIENT_SECRET='<개발용 Procurement 비밀값>' \
ITEM_BASE_URL=http://127.0.0.1:18082 \
INVENTORY_BASE_URL=http://127.0.0.1:18083 \
./gradlew bootRun
```

`AUTH_ISSUER_URI`는 User/Auth가 발급한 JWT의 `iss`와 일치해야 합니다. `AUTH_JWKS_URI`는 Procurement가 공개키를 읽을 수 있는 주소입니다. Compose에서 실행할 때의 예시는 `.env.example`에 있습니다.

DB 연결과 기존 조회 기능만 확인할 때는 `postgres` 프로필을 사용할 수 있습니다. 초안 저장을 검수할 때는 빈 초안으로 Inventory 창고 조회를, 품목이 있는 초안으로 Item 조회까지 확인합니다.

개발용 샘플 주문이 필요하면 `dev`를 추가합니다. DB에 샘플이 참조하는 공급사 코드 `VD-001`부터 `VD-005`가 모두 있으면 샘플 주문을 한 번 적재합니다. 필요한 코드가 바뀌었거나 빠져 있으면 로그에 해당 코드를 표시하고 이 적재를 건너뜁니다. 전체 샘플을 확인할 때는 별도 개발용 DB를 사용합니다. 이후 `dev`를 끄거나 다시 켜도 저장된 주문과 품목은 유지됩니다.

## 구매 주문 초안 수정

`GET /api/purchase-orders/{poNumber}`에서 받은 `data.version`을 `PATCH /api/purchase-orders/{poNumber}`의 요청 본문에 정수로 넣습니다. 수정에 성공하면 응답의 `data.version`으로 화면의 버전을 갱신합니다. `409 PO_VERSION_CONFLICT`를 받으면 상세를 다시 조회하고 변경 내용을 확인한 뒤 저장합니다.

`lines`를 생략하면 품목을 유지합니다. 배열을 보내면 배열에 있는 품목이 수정 후 전체 목록이며, `[]`를 보내면 모두 삭제합니다.

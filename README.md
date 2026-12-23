# 숏스톱 (shortstop)

Instagram **릴스**와 YouTube **쇼츠**를 막고 Instagram **탐색**의 추천 게시물을 가리는 Android 앱. 메시지, 스토리, 검색, 일반 영상은 그대로 쓴다.

- 릴스나 쇼츠에 들어가면 앱을 닫지 않고 바로 앞 화면으로 돌려보낸다.
- 탐색은 썸네일만 가리고 검색창은 남긴다. 원하면 홈 피드도 스토리 줄만 남기고 가린다(기본 꺼짐).
- 꼭 봐야 하면 기다렸다가 5분이나 15분만 연다. 할 때마다 더 오래 기다린다.
- 인터넷 권한이 없다. 접근성 서비스로 두 앱의 화면 구조만 읽고 저장하지 않는다.

> 개발 중이고 배포본은 없다. **실제 Instagram에서는 릴스가 막히는 것(메시지로 받은 릴스 포함)까지만 확인했다. 탐색과 홈 피드 가리기는 0.2.0이 실제 Instagram에서 제대로 가리지 못했다. 고친 0.2.1은 홈과 탐색이 덮이는 것까지 확인했다.** 확인한 범위는 [QA 기록](docs/qa-final.md)에 있다.

<p>
<img src="docs/screenshots/04-guarding.png" width="200" alt="막는 중: 초록 바탕, 끊기지 않은 선 위에 멈춘 공">
<img src="docs/screenshots/07-curtain.png" width="200" alt="막힌 순간: 릴스는 여기까지">
<img src="docs/screenshots/05-waiting.png" width="200" alt="기다리는 중: 남은 15초, 조금씩 벌어지는 선">
<img src="docs/screenshots/06-open.png" width="200" alt="열림: 흙색 바탕, 4분 59초 뒤에 다시 막음">
<img src="docs/screenshots/09-explore.png" width="200" alt="흉내 앱의 탐색: 검색창과 하단 메뉴 사이가 가려짐">
<img src="docs/screenshots/10-feed.png" width="200" alt="흉내 앱의 홈: 스토리 줄과 하단 메뉴 사이가 가려짐">
</p>

## 빌드

JDK 17과 Android SDK(플랫폼 36.1)가 필요하다. Android 10 이상에서 돌아간다.

```sh
./gradlew :app:installDebug      # 설치
./gradlew test lint              # 감지·상태 테스트와 정적 검사
./gradlew :fixture:installDebug :app:connectedDebugAndroidTest   # 에뮬레이터 전용
```

`:fixture`는 Instagram과 패키지 이름이 같은 흉내 앱이다. 진짜 Instagram이 있는 기기에는 설치되지 않는다.

## 구조

| 모듈 | 내용 |
|---|---|
| `core` | 감지 규칙과 상태 계산. Android 없이 테스트한다. 앱 업데이트로 깨지면 [`Rules.kt`](core/src/main/kotlin/app/shortstop/core/Rules.kt)를 고친다 |
| `app` | 접근성 서비스, 막, 덮개, 화면 |
| `fixture` | 배포하지 않는 테스트 앱 |

문서: [설계서](docs/design.md) · [조사](docs/research.md) · [검토 기록](docs/reviews) · [개인정보처리방침](docs/privacy.md)

글꼴은 Black Han Sans와 IBM Plex Sans KR(SIL OFL 1.1)이다. Instagram과 YouTube는 각 회사의 상표이며 이 프로젝트와 관계가 없다.

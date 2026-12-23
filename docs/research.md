# 조사 — 무엇을 확인했고 무엇을 모르는가

> 2026-12-23. 설계(`design.md`)의 근거만 적는다. 레포는 초기 커밋뿐이라 기존 호출부는 없다.

## 1. 실제 YouTube에서 직접 본 것

에뮬레이터(Android 17 / API 37, Play 이미지)에 들어 있는 YouTube **20.10.41**을 로그인 없이 열어 `uiautomator dump`로 봤다.

| 화면 | 관찰 |
|---|---|
| Shorts 탭 | `reel_watch_fragment_root`, `reel_recycler`, `reel_player_page_container`가 화면 대부분을 덮는다. 아래 `pivot_bar` 안에서 content-desc가 `Shorts`인 버튼이 `selected=true` |
| 홈 탭 | 위 id가 없다. `pivot_bar`의 첫 버튼(`홈`)이 `selected=true` |
| 일반 영상 | `watch_player`, `watch_panel` 등이 있고 `reel_*`은 없다 |
| Shorts 탭에서 뒤로 | 홈 탭으로 간다. 앱을 나가지 않는다 |
| `youtube.com/shorts/<일반 영상 id>` 링크 | 일반 플레이어로 열린다 |

탭 이름은 언어 설정이 한국어여도 `Shorts`다.

## 2. Instagram — 화면 구조는 직접 보지 못했다

> 0.1.0을 실기기에 설치한 오너가 진짜 Instagram에서 릴스가 막히는 것을 확인했다. 기기와 앱 버전은 모른다. 메시지로 받은 릴스는 약 2초 늦었고, 0.1.1에서 "바로 막힌다"고 확인했다. 피드·스토리를 잘못 막지 않는지는 아직 듣지 못했다.

Instagram은 로그인이 필요하고, 오너 계정으로 로그인하지 않기로 했다. 아래는 **다른 사람이 공개한 화면 덤프와 관찰 기록**이다. 코드는 가져오지 않고 id 이름이라는 사실만 참고했다.

| 출처 | 내용 |
|---|---|
| `iamabhinav-dev/ZeroOS` `docs/spike/` | 릴스 화면 덤프 2개 모두 `clips_viewer_view_pager`가 있고, 일반 화면 덤프 28개에는 하나도 없다. `clips_tab`은 30개 모두에 있다(하단 탭) |
| 같은 덤프 | `root_clips_layout`도 릴스 2개에만 있고 일반 화면 28개에는 없다. 뷰어의 뿌리라 영상 목록보다 먼저 붙을 수 있다(가정) |
| `SharanSapkota/Unscroll` `app/captures/` | 릴스 화면에 `clips_viewer_view_pager`, `clips_viewer_container` |
| `pyerino/instagram-reelguard` `docs/DETECTION.md` | 453 버전. DM으로 받은 릴스도 같은 뷰어(`root_clips_layout`)를 쓴다. 탭을 옮겨도 이전 탭의 뷰가 계속 붙어 있으므로 **보이는 것만** 세야 한다 |
| `skar404/slowth` `android/docs/view-ids.md` | 459 버전의 하단 탭 `clips_tab`, `feed_tab`. Instagram에서 `reel_viewer_*`는 릴스가 아니라 **스토리**다 |

모르는 것: 릴스 탭에서 뒤로 갔을 때 어디로 가는지, `clips_tab`이 접근성에 `selected`를 알려 주는지. 둘 다 가정으로 두고 설계에 대비책을 넣는다.

## 3. Google Play 정책

- 접근성 도구 선언(`isAccessibilityTool`)은 장애가 있는 사람을 돕는 것이 주목적인 앱만 할 수 있다. 차단 앱은 해당하지 않는다. ([Use of the AccessibilityService API](https://support.google.com/googleplay/android-developer/answer/10964491))
- 선언하지 않은 앱은 앱 안에서 눈에 띄는 고지를 하고 동의를 받아야 한다. 고지는 메뉴·설정에 숨기지 않고, 다른 고지와 섞지 않고, 무엇을 읽어 어디에 쓰는지 밝힌다. 화면을 벗어난 것을 동의로 보지 않고, 저절로 사라지는 메시지로 동의받지 않으며, 동의 전에는 데이터에 접근하지 않는다. ([User Data](https://support.google.com/googleplay/android-developer/answer/10144311))
- 접근성 API로 사용자가 앱·서비스를 끄거나 지우는 것을 막을 수 없다. ([Permissions and APIs that Access Sensitive Information](https://support.google.com/googleplay/android-developer/answer/16558241))
- "X가 일어나면 Y를 한다"는 고정 규칙 자동화는 허용되고, 스스로 판단해 행동하는 자동화는 금지된다.
- 스토어에 낼 때는 접근성 선언 양식과 영상(고지, 동의, 거절, 핵심 기능)이 필요하다. 스토어 설명에도 접근성 API 사용을 적어야 한다.

## 4. Android가 서비스를 막는 경우

- Android 13 이상은 스토어 밖에서 설치한 앱의 접근성 스위치를 "제한된 설정"으로 잠근다. 앱 정보 화면 오른쪽 위 메뉴에서 풀어야 한다. **이 앱은 스토어에 없으므로 대부분의 첫 사용자가 여기서 막힌다.**
- Android 17의 고급 보호 모드는 접근성 도구가 아닌 앱의 접근성 권한을 막고 이미 준 권한도 거둔다([보도](https://www.androidauthority.com/android-17-beta-2-advanced-protection-mode-accessibility-apps-3648860)). 공식 문서에서는 이 제한을 찾지 못했다. 그래서 화면에서는 "잠길 수 있다"고만 말한다. 상태는 `AdvancedProtectionManager`로 읽는다([문서](https://developer.android.com/privacy-and-security/advanced-protection-mode)).
- `uiautomator dump`와 기본 `UiAutomation`은 실행 중 다른 접근성 서비스를 멈춘다. `FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES`로 피할 수 있다. 차단 동작을 `adb`로 볼 때는 화면 캡처와 로그를 쓴다.

## 5. 다른 앱에서 배운 것

Scrolless, AwayDoomscrollin', Shorts-Blocker는 모두 접근성으로 화면을 알아보고 뒤로 보낸다. 코드는 읽거나 복사하지 않았다.

## 6. Instagram의 홈과 탐색 화면 (0.2.0)

진짜 화면을 여전히 직접 보지 못했다. 다른 사람이 공개한 화면 구조 덤프를 더 찾아 **id, 종류, 위치, 선택 여부만** 견줬다. 덤프 파일은 이 레포에 넣지 않았다(글자와 계정 이름이 들어 있다).

| 출처 | 버전 | 내용 |
|---|---|---|
| `masterFuf/taktik-bot` `tests/unit/social_media/instagram/fixtures/` | 410, 447 | 홈·탐색·검색·프로필·메시지·시트 266개 |
| `Mahmoud-Alshinawy/Hush` `app/src/test/resources/screens/instagram/` | 모름 | 22개. 창 목록까지 있다 |
| `SharanSapkota/Unscroll` `app/captures/` | 450 | 홈, 탐색 |
| `iamabhinav-dev/ZeroOS` `docs/spike/` | 모름 | 홈 28개. 다른 덤프와 id가 다르다 |
| `SysAdminDoc/HushGram` `scripts/test-walk-plan.ps1` | 458 | **떠 있는 하단 메뉴**의 위치 |
| `demidovcezar/OffTrack` `apps/android/docs/instagram-screens.md` | 458 | 화면별로 보이는 id |

확인된 것:

| 무엇 | 사실 |
|---|---|
| 탐색 | `explore_action_bar`는 탐색 8개에만 있다. 검색창에 들어가거나 결과·해시태그를 보면 사라진다. 썸네일은 그 아래에서 하단 메뉴 위까지다 |
| 탭 선택 | 믿을 수 없다. 탐색인데 홈 탭이 선택된 덤프가 있고, 선택 표시가 탭이 아니라 안쪽 `tab_icon`에만 있는 버전도 있다 |
| 스토리 줄 | 이름이 셋이다. `reels_tray_container`(대부분), `overlay_stories_tray_container`(내렸다가 조금 올리면 위에 겹쳐 나오는 줄), `recycler_view_container_id`(ZeroOS의 버전. 다른 가로 목록과 시트에도 쓰는 이름이다) |
| 홈에서 스크롤 | 위 막대(`main_feed_action_bar`)와 스토리 줄이 함께 밀려 올라간다. 조금 올리면 막대만 먼저 돌아오기도 한다 |
| 홈에서 들어간 화면 | 제목이 있는 막대(`action_bar_title`)가 137개에 있고 홈·탐색에는 없다 |
| 시트 | 댓글·공유·좋아요 시트가 떠도 아래 홈의 id가 모두 "보인다"고 나온다. 그때는 `bottom_sheet_container`가 보인다. 홈·탐색만 있을 때는 없다 |
| 하단 메뉴 | `tab_bar`. 458의 떠 있는 메뉴에서도 이 id는 화면 폭 전체다([0,2047][1080,2340]). 둥근 막대는 그 안의 탭 다섯 개를 감싼다(첫 탭 [56,2070]) |

덤프는 2026-12-23에 받은 것이다. 견주는 데 쓴 최소한의 id와 위치는 `core/src/test`의 `CoverTest`에 옮겼다.

오너 화면에서 본 것(0.2.1): 하단 메뉴는 양옆과 아래가 떨어진 둥근 막대이고, 스크롤하면 메뉴와 위 막대가 움직인다. 0.2.0의 덮개 양옆에는 폭의 5.6%쯤 되는 틈이 있었다.

모르는 것: 오너의 Instagram 버전, 홈 탭을 다시 누르면 맨 위로 가는지(다른 프로젝트의 설명으로만 읽었다), 가려진 영상이 멈추는지.

접근성 서비스가 읽는 창 목록은 서비스 안에 캐시되고, 시스템은 `TYPE_WINDOWS_CHANGED`를 요청하지 않은 서비스에도 캐시를 맞추려고 보낸다(Android 36 소스의 `AccessibilityCache.CACHE_CRITICAL_EVENTS_MASK`, `AccessibilityInteractionClient.getWindowsOnAllDisplays`). 자주 물어봐도 싸다고 보고 실제로 잰다.

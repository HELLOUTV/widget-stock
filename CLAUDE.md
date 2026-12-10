# 시세 위젯 (widget-stock)

갤럭시 홈 화면용 안드로이드 위젯 앱. 코인·미국 주식·한국 주식·환율·지수를 리스트로 보여줌.
사용자와는 항상 한국어로 대화.

## 구조

- `app/src/main/java/com/sise/widget/`
  - `PriceRepository.kt` — 시세 조회 (업비트 / 야후 v8 chart / 네이버 m.stock), 병렬 조회, 실패 종목은 이전 값을 stale로
  - `Updater.kt` — 조회 → `QuoteCache` 저장 → 위젯 다시 그리기 (Mutex)
  - `PriceWorker.kt` — WorkManager 15분 주기 갱신
  - `PriceWidget.kt` — AppWidgetProvider. 탭하면 `ACTION_REFRESH` → goAsync로 즉시 갱신. 제목 탭은 설정 화면
  - `PriceListService.kt` — 위젯 ListView 각 줄 (상승 빨강 / 하락 파랑)
  - `MainActivity.kt` — 종목 입력 화면 (코인/미국/한국/환율·지수 4칸, 쉼표 구분, `코드:이름`으로 표시 이름 지정)
  - `Prefs.kt`, `QuoteCache.kt` — SharedPreferences 저장
- `.github/workflows/build.yml` — main에 push하면 `assembleRelease` → Releases에 `sise-widget-N.apk` 업로드

## 빌드

- AGP 8.9.1, Kotlin 2.1.20, Gradle 8.14.3(wrapper), compileSdk 35, targetSdk 34, minSdk 26, JDK 17
- 의존성: androidx.work:work-runtime-ktx 2.10.0, kotlinx-coroutines-android 1.9.0
- 빌드는 GitHub Actions에서 함 (로컬은 Android SDK 필요)
- versionCode = `GITHUB_RUN_NUMBER`

## 지킬 것

- `app/keystore/sise-widget.jks` 서명키는 바꾸지 말 것. 바뀌면 폰에서 덮어 설치가 안 되고 앱을 지워야 함
- 의존성을 추가할 땐 꼭 필요한 것만 (AppCompat 등 없이 플랫폼 위젯만 사용 중)

## 아직 검증 안 된 것

- 실기기 미테스트. Android SDK 없이 스텁으로 Kotlin 컴파일 검사만 통과한 상태
- 시세 API 응답 필드는 공개 문서·예제 기준으로 작성 (실제 응답으로 확인 못 함)
  - 업비트 `GET https://api.upbit.com/v1/ticker?markets=KRW-BTC,...` → `market`, `trade_price`, `signed_change_rate`
  - 야후 `GET https://query1.finance.yahoo.com/v8/finance/chart/{심볼}?interval=1d&range=1d` → `chart.result[0].meta.regularMarketPrice`, `previousClose` / `chartPreviousClose`
  - 네이버 `GET https://m.stock.naver.com/api/stock/{코드}/basic` → `stockName`, `closePrice`("71,000" 문자열), `fluctuationsRatio`, `compareToPreviousClosePrice`, `compareToPreviousPrice.name`
  - 야후·네이버는 비공식 API라 막히거나 형식이 바뀔 수 있음

# OrderGuest

안드로이드 키오스크 주문 앱입니다.  
현재 프로젝트에는 GitHub Release 기반의 반자동 업데이트가 포함되어 있습니다.

## 반자동 업데이트 동작 방식

앱 시작 시 아래 순서로 업데이트를 확인합니다.

1. `https://api.github.com/repos/kimsebok/mill-order-guest/releases/latest` 조회
2. 최신 릴리즈의 `tag_name`(예: `v1.2.3`)과 앱 `versionCode` 비교
3. 최신 버전이 있으면 업데이트 다이얼로그 표시
4. 사용자가 승인하면 APK 다운로드
5. 다운로드 완료 후 설치 화면 실행 (최종 설치는 사용자 승인 필요)

## 릴리즈 태그/버전 규칙 (중요)

업데이트 비교는 아래 규칙을 사용합니다.

- 릴리즈 태그 형식: `vMAJOR.MINOR.PATCH` (예: `v1.0.2`)
- 태그는 내부적으로 `major*10000 + minor*100 + patch`로 변환되어 비교됨
- 앱 `versionCode`도 같은 증가 흐름으로 맞춰 관리 권장

예시:

- `v1.0.2` -> `10002`
- `v1.2.3` -> `10203`

## 코드 위치

- 업데이트 매니저: `app/src/main/java/com/example/orderguest/AppUpdateManager.java`
- 시작 시 업데이트 체크: `app/src/main/java/com/example/orderguest/MainActivity.java`
- 권한 설정: `app/src/main/AndroidManifest.xml`

## 배포 체크리스트 (매 릴리즈마다)

1. `app/build.gradle`의 `versionCode`, `versionName` 증가
2. 릴리즈 APK 빌드 (release 서명 포함)
3. GitHub에서 Release 생성 (`v1.2.3` 형식 태그 사용)
4. Release Assets에 APK 업로드 (`.apk` 파일)
5. 설치 기기에서 앱 실행 후 업데이트 팝업 확인

## 설치 기기 사전 설정

- Android 8.0+에서 "알 수 없는 앱 설치 허용"이 필요할 수 있습니다.
- 앱이 설치 권한이 없으면 설정 화면으로 이동해 권한 허용 후 다시 업데이트를 진행하세요.

## 주의사항

- 같은 앱으로 업데이트하려면 항상 동일한 서명키(keystore)로 APK를 서명해야 합니다.
- 서명키가 다르면 기존 앱 위에 업데이트 설치가 실패합니다.
- Private 저장소 사용 시 GitHub API 인증(토큰) 처리가 추가로 필요합니다.

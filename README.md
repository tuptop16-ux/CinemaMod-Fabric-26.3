# CinemaMod-Fabric-26.3

**Minecraft 26.3 (난독화 해제 공식 매핑) + Fabric + JCEF 150 (Chromium 150)** 클라이언트 모드입니다.

## 주요 개선 및 26.3 포팅 내역
- **Minecraft 26.3 네이티브 지원 (Java 25, Fabric Loom 1.19.7, Fabric API `0.165.0+26.3`)**
  - `ScreenBlockEntityRenderer` / `PreviewScreenBlockEntityRenderer`를 MC 26.3 Blaze3D (`BlockEntityRenderState` + `SubmitNodeCollector`) 파이프라인으로 완전 포팅
  - `HudElementRegistry` (재생 중 크로스헤어 숨김), `ClientPlayConnectionEvents.DISCONNECT`, `ClientTickEvents` 기반 공식 Fabric API 이벤트로 전환 (불필요한 구버전 Mixin 제거)
  - `PayloadTypeRegistry` + `StreamCodec` 기반 Protocol V1 (`cinemamod:*`) 채널 완전 호환
  - `InputConstants` (SDL3 입력 체계) 및 `Gui.setScreen` 전환 완료
- **JCEF 150 (Chromium 150) 스레드 안전 오프스크린 렌더링**:
  - `mods/cinemamod-libraries/.bundle-version` 버전을 자동 확인해 구버전 1.21 런타임 DLL이 남아 있어도 자동으로 최신 JCEF 150으로 갱신
  - 프로세스별 격리 프로필(`instance-<pid>`) 및 종료된 프로세스 잔여 폴더 자동 정리
  - `NativeImage` + `DynamicTexture` 기반 스레드 안전 텍스처 업로드 (원시 GL11 호출 제거)
- **인게임 기능 및 한국어 로컬라이징**:
  - `R` 키: 영상 대기열 및 비디오 설정 화면 열기
  - `G` 키: 인게임 유튜브 요청 브라우저 열기 (`영상 요청` 버튼으로 즉시 `/request` 전송 지원)
  - `/cinema` 명령어 연동 시 스크린 삭제/반전 실시간 동기화 (`ScreenManager.syncScreens`)
  - 한국어(`ko_kr.json`) UI/단축키 번역 포함

## 설치 안내
- Releases에서 **`cinemamod-26.3-windows_amd64.jar`** (Windows x64 CEF 150 런타임 내장 올인원)를 받아 `.minecraft/mods/` 폴더에 넣으세요.
- 필수 선행 모드: **Fabric API (`0.165.0+26.3`)**, Java 25 이상.

## 빌드 방법
```bash
./gradlew build --no-daemon
```

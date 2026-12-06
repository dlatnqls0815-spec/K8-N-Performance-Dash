# K8 N Performance Dash (Kia K8 1.6T Hybrid · GL3HEV)

[English](#english) · [최신 릴리스 다운로드 (v1.1.0-k8hev)](https://github.com/dlatnqls0815-spec/K8-N-Performance-Dash/releases/tag/v1.1.0-k8hev) · [연동 사운드 앱: K8 N Active Sound Studio](https://github.com/dlatnqls0815-spec/K8-N-Active-Sound-Studio)

> **원본 프로젝트 출처:** 이 저장소는 [L3V3L-Z3R0/N-Performance-Dash](https://github.com/L3V3L-Z3R0/N-Performance-Dash) (더 뉴 그랜저 IGPE 3.0 LPI용)를 공식 포크하여 **기아 K8 1.6T 하이브리드(GL3HEV, Gen5W V039)** 환경에 맞게 포팅한 버전입니다. 원본 프로젝트와 원저작자(L3V3L-Z3R0)의 구조와 디자인을 기반으로 K8 하이브리드 전용 주행 모드·서스펜션·가상 RPM·Gen3 CAN-FD 입력을 추가했습니다.

---

## K8 1.6T 하이브리드 주요 변경 사항

| 항목 | 그랜저 IGPE 원본 | K8 1.6T 하이브리드 포팅 (v1.1.0-k8hev) |
| --- | --- | --- |
| 대상 차량 / 펌웨어 | 2020 더 뉴 그랜저 IGPE 3.0 LPI (`96560G8JA0`) | 기아 K8 1.6T 하이브리드 GL3HEV (`96560N0000`, `GL3HEV.KOR.0000.V039.001.260902`) |
| CAN 수신 방식 | Gen2 `hscan_mux` | Gen3 CAN-FD (`micomFunctionFD` 2-byte big-endian) + `BCM` 차속(`/2.0`) + `ISystemService` 개별 모드(`tx 49`) |
| 중단 정보 카드 (5개 → **6개**) | 외기온 · 변속기 오일 · 냉각수 · 엔진 오일 · 스티어링 휠 | 외기온 · 변속기 오일 · 냉각수 · 엔진 오일 · **스티어링 휠** · **서스펜션 (ECS)** (5개 테마 전체 반영) |
| 엔진 모드 개별 표시 | 상단 단일 드라이브 모드 | 상단 모드 + `ENGINE` 영역에 독립 **엔진 모드 배지(`ECO` / `NORMAL` / `SPORT` / `SMART`)** 추가 (MY DRIVE 개별 조합 확인 가능) |
| 하이브리드 EV 표시 | 없음 | `ECO` / `SMART` / `MY DRIVE(엔진 ≠ SPORT)` 주행 중 EV 구동 시 RPM 옆 초록색 **`EV`** 배지 표기 |
| SPORT 6단 가상 RPM | 실측 엔진 RPM 전용 | `SPORT` 및 `MY DRIVE(엔진 = SPORT)`에서 K8 6단(`A6MF2H-2`) 기어비와 차속 기반 **가상 RPM(`V-RPM` + `S1–S6`)** 표기 |
| N ASS 사운드 연동 | 그랜저용 N ASS 0.11.0 | [K8 N Active Sound Studio (`v0.11.0-k8hev`)](https://github.com/dlatnqls0815-spec/K8-N-Active-Sound-Studio)와 동일 인증서 서명, 하단 스위치·설정 바로가기 연동 |

### 6단 가상 RPM 모델 (`K8VirtualRpmModel`)
- 기아 K8 1.6T 하이브리드 6단 자동변속기(`A6MF2H-2`) 기어비 `{4.639, 2.826, 1.841, 1.386, 1.000, 0.772}`, 종감속비 `3.648`, 후진 `3.385`, 타이어 외경 `2.130 m` 기준
- `SPORT` / `MY DRIVE(엔진 = SPORT)` 화면에서는 EV 개입 여부와 무관하게 연속적인 가상 RPM과 `S1–S6` 단수를 표시합니다.
- `ECO` / `SMART` / `MY DRIVE(엔진 ≠ SPORT)`에서는 실측 엔진 RPM을 우선 표시하고, 전기 주행(EV) 시 **`EV`** 배지를 함께 표시합니다.

---

## K8 대시보드 미리보기 (1920×720 실제 렌더링)

### SPORT 모드 — 6단 가상 RPM (`V-RPM`, `S3`, N 카본 테마)
![K8 SPORT V-RPM Carbon](docs/k8-previews/sport-vrpm-carbon.png)

### MY DRIVE 개별 조합 (서스펜션 SPORT / 스티어링 SPORT / 엔진 ECO + EV 주행)
![K8 MY DRIVE Mixed EV](docs/k8-previews/mydrive-mixed-ev.png)

### ECO 모드 + EV 주행 (N 오리지널 테마)
![K8 ECO EV Original](docs/k8-previews/eco-ev-original.png)

---

## 설치 방법 (K8 1.6T 하이브리드 · NEMESIS 필수)

### 대상 사양 확인
| 항목 | 포팅 기준 사양 |
| --- | --- |
| 차량 | 기아 K8 1.6T 하이브리드 (GL3HEV, 6단 자동, ECS 장착) |
| 순정 헤드유닛 | 한국형 Gen5W, 품번 `96560N0000` (`wp_daudioplus_gl3hev_kr`) |
| 펌웨어 | `GL3HEV.KOR.0000.V039.001.260902` |

> **중요:** K8 Gen5W 헤드유닛은 순정 서명이 아닌 APK의 일반 `adb install`을 차단합니다(`INSTALL_PARSE_FAILED_INCONSISTENT_CERTIFICATES`). 반드시 **NEMESIS 패키지(`-Nemesis.zip`)**로 설치해 주세요.

### 권장 설치 순서 (N ASS 연동 사용 시)
1. **먼저** [K8 N Active Sound Studio (`v0.11.0-k8hev`)](https://github.com/dlatnqls0815-spec/K8-N-Active-Sound-Studio/releases/tag/v0.11.0-k8hev)를 설치합니다. (`CONTROL_POWER` 서명 권한을 정의하는 앱이므로 먼저 설치해야 대시보드 하단 스위치가 바로 연동됩니다.)
2. **그다음** 이 저장소의 [릴리스](https://github.com/dlatnqls0815-spec/K8-N-Performance-Dash/releases/tag/v1.1.0-k8hev)에서 `K8-N-Performance-Dash-1.1.0-k8hev-Nemesis.zip`을 내려받습니다.
   - **USB + NEMESIS Manager:** ZIP 파일을 USB에 넣고 주차 상태에서 NEMESIS Manager로 설치합니다.
   - **ADB (`nemesis install`):**
     ```sh
     adb push K8-N-Performance-Dash-1.1.0-k8hev-Nemesis.zip /data/local/tmp/
     adb shell nemesis install /data/local/tmp/K8-N-Performance-Dash-1.1.0-k8hev-Nemesis.zip
     adb shell rm -f /data/local/tmp/K8-N-Performance-Dash-1.1.0-k8hev-Nemesis.zip
     ```
3. NEMESIS 앱 목록에서 **N 퍼포먼스 대시**를 실행합니다.

> **주의:** 이 릴리스의 두 앱(`K8-N-Performance-Dash` + `K8-N-Active-Sound-Studio`)은 같은 배포 서명 인증서로 서명되어 있습니다. 소스를 직접 빌드해 서명할 경우 두 앱을 동일한 키스토어로 서명해야 하단 사운드 전원 스위치가 동작합니다.

---

## 검증 현황 (정직한 기록)

- **PC 자동 검증 완료:**
  - Java/JVM 단위 테스트 5개 스위트 통과 (`AutoGearTest` 27, `InitialDisplayTest` 118, `K8HevPortTest` 566, `LatestUiBridgeTest` 372, `ViewportBoundsTest` 13)
  - 5개 테마 배경/미리보기 리렌더링 및 실제 1920×720 WebView/Chromium 렌더링 레이아웃 검증 완료
  - Android 4.4.2(API 19) `apksigner` v1+v2 서명 검증 통과
- **실차 설치 검증 완료 (`GL3HEV.KOR.0000.V039.001.260902`):**
  - 7개 `/system/framework`·`hscand` 파일 해시·프로필 일치 확인
  - NEMESIS `compat=full` 및 `nemesis install` 정상 설치 (`com.grandeur5w.performance`, `versionCode=61`)
  - `com.grandeur5w.activesound.permission.CONTROL_POWER` 권한 정상 승인 확인
- **실차 주행 확인 예정:**
  - 설치 시점 차량 주행 중 안전상의 이유로 앱 UI 강제 실행은 보류했으며, 정차·주행 중 실시간 CAN-FD 개별 게이지(변속기/엔진오일 온도, 브레이크 압력, 조향각, G-Force) 및 EV ↔ SPORT V-RPM 전환 표시 확인은 실주행 테스트 후 보완 예정입니다.

---

## 소스에서 빌드하기

자세한 빌드 환경은 [docs/build.md](docs/build.md)를 참고하세요. (JDK 17+, Android SDK Platform 19, Build-Tools `aapt2` / `d8` / `zipalign` / `apksigner`, Python 3.9+)

```sh
python3 build.py
```

생성된 `build/N-Performance-Dash-ko-unsigned.apk`를 `zipalign` 후 본인의 키스토어로 v1+v2 서명해 사용합니다.

---

## English

> **Upstream attribution:** This repository is a fork of [L3V3L-Z3R0/N-Performance-Dash](https://github.com/L3V3L-Z3R0/N-Performance-Dash) (originally built for the Hyundai Grandeur IGPE 3.0 LPI), ported to the **Kia K8 1.6T Hybrid (GL3HEV, Korean Gen5W `GL3HEV.KOR.0000.V039.001.260902`, part `96560N0000`)**.

### Key Changes for Kia K8 1.6T Hybrid (`v1.1.0-k8hev`)
- **6-card middle row across all 5 themes:** `Ambient | ATF | Coolant | Engine Oil | Steering | Suspension (ECS)`, plus an independent **Engine Mode badge** (`ECO / NORMAL / SPORT / SMART`) under `ENGINE` so MY DRIVE custom combinations are visible at a glance.
- **Hybrid EV indicator & 6-speed Sport Virtual RPM (`K8VirtualRpmModel`):**
  - Shows a green **`EV`** badge alongside real engine RPM in `ECO`, `SMART`, and `MY DRIVE (Engine != SPORT)`.
  - Shows calculated 6-speed (`A6MF2H-2`) virtual RPM (`V-RPM` + `S1–S6`) from speed and gear in `SPORT` and `MY DRIVE (Engine == SPORT)`.
- **Gen3 CAN-FD telemetry:** Decodes K8 Gen3 CAN-FD (`micomFunctionFD`) frames alongside `BCM.getSpeed_KMHUnit() / 2.0` and `ISystemService.getIndividualDriveMode()` (`tx 49`).
- **Paired with [K8 N Active Sound Studio](https://github.com/dlatnqls0815-spec/K8-N-Active-Sound-Studio):** Signed with the same certificate so the dashboard power toggle and shortcut bind to `PerformancePowerService` cleanly.

### Installation
1. Install [K8 N Active Sound Studio (`v0.11.0-k8hev`)](https://github.com/dlatnqls0815-spec/K8-N-Active-Sound-Studio/releases/tag/v0.11.0-k8hev) first via NEMESIS so the `CONTROL_POWER` signature permission is registered.
2. Install `K8-N-Performance-Dash-1.1.0-k8hev-Nemesis.zip` from [Releases](https://github.com/dlatnqls0815-spec/K8-N-Performance-Dash/releases/tag/v1.1.0-k8hev) via NEMESIS Manager (USB) or `adb shell nemesis install`.

### Verification Status
- Verified on PC: all 5 JVM test suites (`AutoGearTest`, `InitialDisplayTest`, `K8HevPortTest`, `LatestUiBridgeTest`, `ViewportBoundsTest`), 1920×720 WebView rendering across themes, and v1+v2 APK signing.
- Verified on live K8 GL3HEV V039: OEM framework hashes, `nemesis install` (`compat=full`), and `CONTROL_POWER` permission grant.
- Pending road verification: live on-screen telemetry check for every CAN-FD sensor card and EV ↔ SPORT V-RPM transitions while driving.

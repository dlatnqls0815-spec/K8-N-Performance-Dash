# K8 N Performance Dash (Kia K8 Hybrid 6AT & Gasoline/LPi 8AT · GL3)

[English](#english) · [최신 릴리스 다운로드 (v1.2.1-k8)](https://github.com/dlatnqls0815-spec/K8-N-Performance-Dash/releases/tag/v1.2.1-k8) · [연동 사운드 앱: K8 N Active Sound Studio](https://github.com/dlatnqls0815-spec/K8-N-Active-Sound-Studio)

> **원본 프로젝트 출처:** 이 저장소는 [L3V3L-Z3R0/N-Performance-Dash](https://github.com/L3V3L-Z3R0/N-Performance-Dash) (더 뉴 그랜저 IGPE 3.0 LPI용)를 공식 포크하여 **기아 K8 (GL3 Gen5W) 1.6T 하이브리드(6단) 및 가솔린/LPi(8단)**를 하나의 앱에서 자동 판별해 지원하도록 포팅한 버전입니다.

---

## v1.2.1-k8 변경 내용

- **로그 저장 버튼:** 화면 오른쪽 위(설정 톱니 옆)와 설정 메뉴의 "로그 저장 (USB)". 누르면 USB 최상위에 `K8-NPerf-log-<날짜-시각>.txt`를 저장합니다(USB가 없으면 내부 저장소). 최근 표시값·주행 모드 원본·차가 보내는 모든 CAN-FD 레코드(바이트별 범위와 시계열)가 들어 있어, 안 나오는 값을 찾는 데 씁니다.
- **스티어링 휠·서스펜션 칸:** K8 주행 모드 값(1 NORMAL, 2 ECO, 3 SPORT, 6 MY DRIVE/SMART)을 CAN DB 세대 값과 관계없이 풀도록 고쳐, MY DRIVE에서 칸이 비던 경로를 막았습니다.
- **타이어 공기압(추정):** TPMS_01 레코드의 바이트 4~7을 FL·FR·RL·RR psi로 읽고, 네 값이 모두 15~60이며 서로 비슷할 때만 표시합니다. 실차 확인 전입니다.
- **아직 안 되는 것:** 변속기 오일·엔진 오일 온도, 배터리 전압은 K8 순정 해석 코드에도 없는 신호라 실차 로그로 위치를 찾은 뒤 지원합니다. 표시가 안 되면 주행 후 **로그 저장** 파일을 이슈로 남겨 주세요.

## 지원 차종 자동 판별 (`v1.2.0-k8`)

하나의 설치 파일로 차량의 헤드유닛 빌드·OEM 피처(`com.hkmc.hardware.hev`)를 자동 판별해 알맞은 CAN-FD 테이블과 변속기 모델로 동작합니다.

| 항목 | K8 1.6T 하이브리드 (6AT · `GL3HEV`) | K8 가솔린 2.5 / 3.5 · LPi (8AT · `GL3`) |
| --- | --- | --- |
| 상단 차량 표시 | `K8 · 1.6T HYBRID` | `K8 · GASOLINE 8AT` |
| Gen3 CAN-FD 테이블 | `CanGEN3HevMessage` (`0x0044`, `0x0063`, `0x0066`, `0x007d`, `0x00c4`, `0x00f7`, `0x0102`) | `CanGEN3GeneralMessage` (`0x0029`, `0x0049`, `0x004b`, `0x004c`, `0x0070`, `0x00b3`, `0x00af`, `0x00c6`) |
| RPM 표시 방식 | ECO/스마트/마이(비-SPORT): 실측 RPM + **`EV` 배지**<br>SPORT / 마이(엔진 SPORT): 6단 가상 **`V-RPM`** | **전 모드 실측 엔진 RPM 직접 연동** (`EMS_01_10ms_3`, 0.25 rpm/LSB, EV/V-RPM 배지 없음) |
| 기어 단수 표시 | 6단(`A6MF2H-2`) `D1–D6` / `S1–S6` / 수동 `1–6` | **8단(`A8LF1`/`A8MF1`) 실측 RPM·속도 비율 계산 `D1–D8` / `S1–S8` / 수동 `1–8`** |
| 중단 6카드 (5개 테마 공통) | 외기온 · 변속기 오일 · 냉각수 · 엔진 오일 · **스티어링 휠** · **서스펜션(ECS)** | 동일 (6카드 + `ENGINE` 영역 독립 엔진 모드 배지 `ECO/NORMAL/SPORT/SMART`) |
| N ASS 연동 | 6단 가상 RPM 연속 연동 (EV 구간 유지) | 실측 엔진 RPM + 8단 직접 연동 |

### 변속기 기어비 기준
- **하이브리드 6단 (`K8VirtualRpmModel`, `A6MF2H-2`):** `{4.639, 2.826, 1.841, 1.386, 1.000, 0.772}`, 종감속 `3.648`, 후진 `3.385`, 타이어 외경 `2.130 m`
- **가솔린/LPi 8단 (`K8GasolineGearModel`, `A8LF1`/`A8MF1`):** `{4.808, 2.901, 1.864, 1.424, 1.219, 1.000, 0.799, 0.648}`, 기준 종감속 `3.578` (3.5 FWD `3.510` 및 2.5 / 3.5 AWD `3.648` 모두 오차 ±1.9% 이내로 1~8단 판별)

---

## 대시보드 미리보기 (1920×720 실제 렌더링)

### K8 가솔린 8AT — SPORT 모드 (실측 RPM + `S5`, N 카본 테마)
![K8 Gasoline 8AT SPORT S5 Carbon](docs/k8-previews/gasoline-sport-s5-carbon.png)

### K8 가솔린 8AT — NORMAL 고속 주행 (실측 RPM + `D8`, 아크틱 화이트 테마)
![K8 Gasoline 8AT NORMAL D8 Arctic](docs/k8-previews/gasoline-normal-d8-arctic.png)

### K8 하이브리드 6AT — SPORT 모드 (가상 `V-RPM` + `S3`, N 카본 테마)
![K8 HEV SPORT V-RPM Carbon](docs/k8-previews/sport-vrpm-carbon.png)

### K8 하이브리드 6AT — MY DRIVE 개별 조합 + EV 주행
![K8 HEV MY DRIVE Mixed EV](docs/k8-previews/mydrive-mixed-ev.png)

### K8 하이브리드 6AT — ECO 모드 + EV 주행 (N 오리지널 테마)
![K8 HEV ECO EV Original](docs/k8-previews/eco-ev-original.png)

---

## 설치 방법 (K8 Gen5W · NEMESIS 필수)

### 대상 사양
- **K8 1.6T 하이브리드:** 한국형 Gen5W `GL3HEV.KOR.0000.V039.001.260902` (`wp_daudioplus_gl3hev_kr`, 품번 `96560N0000`) — 7개 순정 프레임워크 파일 SHA-256 검증
- **K8 가솔린 2.5 / 3.5 · LPi:** 한국형 Gen5W `GL3.KOR...` / `GL3_22.KOR...` (`wp_daudioplus_gl3*`, `tcc803x`, Android 4.4.2, Gen3 CAN-FD VCRM, `hev=false`) — 7개 순정 프레임워크 파일 존재·읽기 검증

> **중요:** K8 Gen5W 헤드유닛은 순정 서명이 아닌 APK의 일반 `adb install`을 차단합니다(`INSTALL_PARSE_FAILED_INCONSISTENT_CERTIFICATES`). 반드시 **NEMESIS 패키지(`-Nemesis.zip`)**로 설치해 주세요.

### 설치 순서 (N ASS 연동 사용 시)
1. **먼저** [K8 N Active Sound Studio (`v0.12.0-k8`)](https://github.com/dlatnqls0815-spec/K8-N-Active-Sound-Studio/releases/tag/v0.12.0-k8)를 설치합니다.
2. **그다음** 이 저장소의 [릴리스](https://github.com/dlatnqls0815-spec/K8-N-Performance-Dash/releases/tag/v1.2.1-k8)에서 용도에 맞는 파일을 내려받습니다:
   - **USB 꽂아서 자동 설치 (추천):** **`K8-N-Performance-Dash-1.2.1-k8-USB-install.zip`**
     - 압축을 **USB 최상위(루트)**에 그대로 풉니다 (`NEMESIS.data` + `packages/` 구조 생성). 주차 상태에서 차량에 USB를 꽂고 팝업에서 **예**를 누릅니다.
     - *(이미 설치된 차에 덮어쓸 때는 `K8-N-Performance-Dash-1.2.1-k8-USB-update.zip`을 쓰거나, USB 최상위 `NEMESIS.data`의 `type=install`을 `type=update`로 변경)*
   - **NEMESIS Manager에서 직접 선택 / ADB 설치:** **`K8-N-Performance-Dash-1.2.1-k8-Nemesis.zip`**
     - **주의: `-Nemesis.zip`은 압축을 풀지 말고 `.zip` 그대로** 사용하세요. (압축을 USB 최상위에 풀면 `Invalid package descriptor` 오류가 납니다.)
     ```sh
     adb push K8-N-Performance-Dash-1.2.1-k8-Nemesis.zip /data/local/tmp/
     adb shell nemesis install --update /data/local/tmp/K8-N-Performance-Dash-1.2.1-k8-Nemesis.zip
     adb shell rm -f /data/local/tmp/K8-N-Performance-Dash-1.2.1-k8-Nemesis.zip
     ```
     *(최초 설치 시에는 `--update` 없이 `nemesis install` 실행)*
3. 기존 `v1.1.0-k8hev`와 동일한 배포 서명 인증서를 사용하므로 설정을 유지한 채 바로 업데이트됩니다.

---

## 검증 현황 (정직한 기록)

- **PC 자동 검증 완료:**
  - Java/JVM 단위 테스트 5개 스위트 총 **1,153건 통과** (`AutoGearTest` 27, `InitialDisplayTest` 118, `K8HevPortTest` 623 [HEV 6AT + 가솔린 8AT 포함], `LatestUiBridgeTest` 372, `ViewportBoundsTest` 13)
  - 가솔린 Gen3 CAN-FD 테이블(`CanGEN3GeneralMessage` / `CanGEN3Csm`)은 실제 K8 Gen5W 순정 `com.infobank.odex` 역어셈블 결과와 1:1 대조 검증
  - 1920×720 WebView/Edge 렌더링(가솔린 Carbon S5 / Arctic D8 / 하이브리드 EV·V-RPM) 및 API 19 에뮬레이터 업그레이드 설치 + `CONTROL_POWER` 권한 승인 확인
- **실차 검증 현황:**
  - **K8 1.6T 하이브리드 (`GL3HEV` V039):** 순정 해시·NEMESIS 설치·권한 승인 완료 (실주행 화면 게이지 점검 대기)
  - **K8 가솔린/LPi (`GL3` 8AT):** 오프라인 OEM `com.infobank.odex` 기반 CAN-FD 매핑 + PC 단위 테스트·렌더링 검증까지 완료했으며, **가솔린 실차 헤드유닛 장착·주행 시험은 아직 미확인**입니다. 실차에서 동작하지 않거나 특정 게이지가 안 뜨면 설정 → **진단 로그 내보내기** 결과로 이슈를 남겨 주세요.

---

## 소스에서 빌드하기

자세한 빌드 방법은 [docs/build.md](docs/build.md)를 참고하세요.

```sh
python3 build.py
```

---

## English

> **Upstream attribution:** Fork of [L3V3L-Z3R0/N-Performance-Dash](https://github.com/L3V3L-Z3R0/N-Performance-Dash) ported to **Kia K8 (GL3 Gen5W)** with automatic runtime detection for both **1.6T Hybrid (6AT)** and **Gasoline / LPi (8AT)**.

### Dual Powertrain Support (`v1.2.0-k8`)
- **K8 1.6T Hybrid (`GL3HEV`, 6AT):** Uses `CanGEN3HevMessage` CAN-FD codes, displays `K8 · 1.6T HYBRID`, green **`EV`** badge in ECO/SMART/MY DRIVE, and 6-speed (`A6MF2H-2`) virtual **`V-RPM` + `S1–S6`** in SPORT / MY DRIVE (Engine=SPORT).
- **K8 Gasoline / LPi (`GL3`, 8AT):** Uses `CanGEN3GeneralMessage` CAN-FD codes (`0x0029` CLU speed, `0x0049` `EMS_01_10ms_3` real RPM, `0x004b` coolant, `0x004c` 10-bit pedal, `0x0070` 12-bit brake, `0x00b3` `TCU_01_10ms_1` selector, `0x00af` SAS, `0x00c6` YRS), displays `K8 · GASOLINE 8AT`, links **real engine RPM directly** in all modes (no EV/V-RPM badges), and displays **`D1–D8` / `S1–S8` / `1–8`** via 8-speed (`A8LF1`/`A8MF1`) speed/RPM ratio estimation.
- **Shared UI:** 6-card middle row (`Ambient | ATF | Coolant | Engine Oil | Steering | Suspension`) across all 5 themes, independent `ENGINE` mode badge, and matching signing certificate with [K8 N Active Sound Studio (`v0.12.0-k8`)](https://github.com/dlatnqls0815-spec/K8-N-Active-Sound-Studio/releases/tag/v0.12.0-k8).

### Verification Status
- PC tests passed (5 JVM suites, 1,153 checks), OEM `com.infobank.odex` Gen3 ICE/HEV CAN-FD tables verified, 1920×720 renders verified for both Gasoline 8AT and Hybrid 6AT, and API 19 in-place upgrade verified.
- Live on-car install verified on Kia K8 1.6T Hybrid (`GL3HEV.KOR.0000.V039.001.260902`); **live on-car testing on a K8 Gasoline 8AT vehicle is still pending** — bug reports with exported diagnostic logs are welcome!

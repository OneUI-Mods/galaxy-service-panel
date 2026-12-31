# Galaxy Service Panel

[日本語](../README.md) · [English](../README.en.md) · [**한국어**](README.ko.md) · [简体中文](README.zh-CN.md) · [繁體中文](README.zh-TW.md) · [Русский](README.ru.md) · [Português (Brasil)](README.pt-BR.md) · [Bahasa Indonesia](README.id.md) · [Türkçe](README.tr.md) · [Español](README.es.md)

Galaxy Service Panel은 Samsung Service Mode를 보기 쉽게 정리해 주는 Vector 모듈입니다. Service Mode는 Samsung 전화 앱 키패드에서 `*#0011#`을 입력하면 열립니다.

## 지원 환경

- Android 15~17을 실행하는 Galaxy 기기(`arm64-v8a`, `minSdk = 35`, `targetSdk = 37`)
- libxposed API 102를 지원하는 Vector

Android 17이 탑재된 Galaxy S26 Ultra 실기기에서 동작을 확인했습니다. Service Mode 화면 구성과 필요한 클래스·메서드가 일치하는 경우에만 서식을 적용하며, 미지원 화면에서는 기본 표시를 유지합니다.

## 설치 및 사용 방법

1. [OneUI Mods Manager](https://github.com/OneUI-Mods/OneUIModsManager) 또는 [Releases](https://github.com/OneUI-Mods/galaxy-service-panel/releases)에서 서명된 릴리스 APK를 설치합니다.
2. Vector에서 Galaxy Service Panel을 활성화하고 적용 대상으로 **Service mode RIL**을 선택합니다.
3. 최초 설치 및 업데이트 후에는 전화 프로세스에 모듈을 로드합니다. Service Mode가 닫혀 있는 대기 상태에서는 Vector의 핫 리로드도 사용할 수 있습니다.
4. Samsung 전화 앱 키패드에서 `*#0011#`을 입력합니다.

Service Mode는 전화 기능과 동일한 프로세스에서 동작합니다. 프로세스 재로드가 필요한 경우 통화나 통신이 잠시 끊겨도 괜찮은 시점에 진행해 주세요.

## Service Mode 표시

- 진단 값을 SIM 및 연결, LTE(4G), NR(5G)으로 구분해 표시하며 화면 너비와 글꼴 크기에 맞춰 항목 이름과 값을 자동 줄바꿈합니다.
- **원문** 탭에서 원본 줄 번호와 텍스트를 확인할 수 있으며, 행을 길게 눌러 **복사**를 선택하면 해당 행의 원문을 복사할 수 있습니다.
- 기본 메뉴 조작과 실시간 진단 값 갱신도 그대로 동작합니다.

### 문자열 호환성

행이 사라지거나 문자가 누락되지 않도록 줄바꿈 없는 공백(NBSP) 등 특수 공백 문자를 그대로 유지합니다.

## 외관 및 설정

설정 화면은 Material 3 라이트/다크 테마와 10개 언어 표시를 지원합니다. 상단 툴바의 **언어** 메뉴에서 언제든지 표시 언어를 전환할 수 있습니다.

- **표시** — 서식 적용 켜기/끄기 및 글꼴 크기(12~20 sp)를 설정합니다. 지원 기기에서는 배경화면에 연동되는 동적 색상(Material You)을 전환할 수 있으며, 끄거나 미지원 기기에서는 기본 블루 테마를 사용합니다.
- **미리보기** — 샘플 데이터로 화면 구성을 확인합니다.
- **정보** — 모듈 상태를 확인하고 **오픈소스 라이선스**에서 라이브러리 목록 검색 및 라이선스 전문 열람·복사를 이용할 수 있습니다.

## 지원 언어

다음 10개 언어를 지원합니다.

- 日本語 / English / 한국어 / 简体中文 / 繁體中文 / Русский / Português (Brasil) / Bahasa Indonesia / Türkçe / Español

툴바 메뉴의 **앱 내 언어 선택기(10개 언어 + 시스템 언어)**뿐만 아니라 Android 13 이상 OS의 **설정 → 애플리케이션 → 앱 언어**에서도 표시 언어를 변경할 수 있습니다(`android:localeConfig` 지원).

## 부팅 후 최초 잠금 해제

설정이나 캐시된 탐색 결과를 사용하는 초기화는 부팅 후 최초 잠금 해제 시 수행됩니다. Android 잠금 해제 이벤트를 수신하므로 주기적 확인이나 상주 서비스가 필요 없으며, 다시 잠가도 초기화를 반복하지 않고 화면 꺼짐 시 절전 및 보안 동작을 유지합니다.

## 충돌 보호

서식 적용 중 오류가 발생하면 기본 표시로 복귀합니다. `xposed-runtime-kit` 기반의 공통 충돌 보호(`PhoneGuard`)는 서식 화면 표시 중 **2분 이내에 3회** 충돌이 감지되면 서식 적용을 자동으로 중지합니다. Service Mode와 무관한 백그라운드 ANR, 수동 재로드, 원인 불명의 종료는 집계하지 않습니다.

모듈 버전, 대상 앱 버전, OS 빌드 지문(`Build.FINGERPRINT`) 중 하나라도 변경되면 보호 상태가 자동으로 초기화됩니다. **정보** 탭의 **보호 해제 후 활성화**에서 수동으로 재개할 수도 있습니다.

메인 스레드 멈춤을 방지하기 위해 `PhoneGuard`는 디스크 기록과 상태 조회를 전용 백그라운드 스레드에서 처리합니다. 또한 ART 메서드 인라이닝으로 인한 후킹 누락을 방지하기 위해 공용 `InlineDeoptimizer`를 사용합니다.

## 업데이트 후 호환성 확인

대상 앱을 업데이트한 뒤에는 Galaxy Service Panel을 한 번 열어 준비가 완료된 후 Service Mode를 다시 열어 주세요. 다른 OneUI Mods 앱은 필요하지 않습니다.

DexKit 탐색 결과는 앱 내부에 캐시되며 모듈·대상 앱·OS 조합별 세대로 관리됩니다. 동일 세대에서는 재탐색 없이 캐시를 재사용하고, 대상을 유일하게 식별할 수 없는 기능은 적용하지 않습니다. 모든 OS 및 앱 업데이트 호환성을 보장하지는 않습니다.

## 제한 사항

변경하는 것은 화면 표시뿐입니다. 모뎀 설정, 주파수, SIM 설정, 진단 갱신 주기는 변경하지 않으며 진단 값을 저장하거나 전송하지 않습니다. 전화 프로세스나 기기를 자동으로 재시작하지 않습니다.

## 릴리스 APK 최적화

R8로 DEX와 리소스를 축소하고 네이티브 라이브러리는 `arm64-v8a`, 언어 리소스는 지원 10개 로케일로 한정하여 APK 크기와 전화 프로세스의 상주 DEX 메모리 사용량을 줄였습니다.

## 개발 및 라이선스

빌드 절차, 내부 구조 및 검증 방법은 [개발자 가이드(일본어)](development.md)와 [빌드 환경](build-environment.md)을 참고하세요. 버그는 기기 모델명, OS 및 대상 앱 버전, 재현 절차와 함께 [Issues](https://github.com/OneUI-Mods/galaxy-service-panel/issues)로 제보해 주세요.

모듈 본체 라이선스는 [LICENSE](../LICENSE), 의존성 라이선스는 앱 내 또는 동봉된 제3자 고지를 참고하세요. Samsung 공식 앱이 아닙니다.

[OneUI Mods 앱 목록](https://github.com/OneUI-Mods)

## 개발 후원하기

이 프로젝트가 도움이 되었다면 [GitHub Sponsors](https://github.com/sponsors/ryuya0124)를 통해 개발을 후원해 주세요.

[![개발 후원하기](https://img.shields.io/badge/Sponsor-EA4AAA?style=for-the-badge&logo=githubsponsors&logoColor=white)](https://github.com/sponsors/ryuya0124)

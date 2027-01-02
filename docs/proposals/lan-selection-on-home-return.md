# 홈을 다시 열어도 마지막으로 확인한 LAN 선택 유지

우선순위 높음 · RTMP 수신 준비 화면 · 구현 전 검토용

## 사용자에게 생기는 문제

Wi-Fi와 유선 LAN을 함께 쓰는 태블릿에서 유선 LAN을 선택한 뒤 설정 탭을 보고 홈으로 돌아온다. 이때 유선 정보 조회가 일시적으로 실패하면 Wi-Fi가 선택된다. 두 네트워크가 모두 정상으로 돌아와도 사용자가 고른 유선 주소는 복구되지 않는다. 이 상태에서 수신을 시작하면 송신자가 예상한 주소와 달라질 수 있다.

## 근거와 재현

검토 대상은 [개발 PR #1](https://github.com/WaraGe/PadCast/pull/1)의 [17ded7d](https://github.com/WaraGe/PadCast/commit/17ded7d0741a03707442261b6cffbe1d0a122ad4)이다. main의 출시 버전에서 확인한 증상으로 간주하지 않는다. 구현 전 최신 코드에서 다시 확인한다.

1. [MainActivity.java](https://github.com/WaraGe/PadCast/blob/17ded7d0741a03707442261b6cffbe1d0a122ad4/src/dev/warage/padcast/MainActivity.java#L696-L764)의 LanCard는 새로 만들어질 때 initialized가 false다. 기존의 부분 조회 방어가 첫 update에서는 작동하지 않는다. 직전 커밋은 주소 변경 탭만 보호한다.
2. Wi-Fi 192.168.1.8(핸들 101), 유선 10.0.0.5(202) 순서로 display 후 next로 유선을 선택한다. 새 카드 첫 조회에서 Wi-Fi만 들어 있는 불완전한 결과를 전달한다.
3. [LanSelection.display](https://github.com/WaraGe/PadCast/blob/17ded7d0741a03707442261b6cffbe1d0a122ad4/src/dev/warage/padcast/LanSelection.java#L28-L50)가 선택을 Wi-Fi로 바꾼다. 두 주소로 재조회해도 Wi-Fi는 여전히 목록에 있으므로 그대로 유지된다.
4. 실제 LanSelection과 카드 초기화 조건을 사용한 로컬 JVM 모의 테스트에서 forStart 결과가 10.0.0.5 대신 192.168.1.8이었다. 실기기에서 네트워크 장애를 유발해 확인한 결과는 아니다.

## 구현 방향

- 카드보다 오래 유지되는 LanSelection에서 마지막으로 완료된 조회 결과와 선택을 관리한다. 불완전한 조회로는 어느 쪽도 덮어쓰지 않는다. 주소 변경 가능 여부도 같은 결과에서 계산한다.
- 최초 조회가 불완전하면 ‘네트워크 확인 중’을 표시하고 재조회한다. 완료된 빈 목록은 ‘주소 없음’으로 구별한다. 재조회 결과가 이전과 같아도 확인 중 표시를 해제한다.
- 수신 시작 시 새로 완료된 조회로 주소와 네트워크 핸들을 검증한다. 이전 주소만으로 자동 시작하거나 다른 네트워크로 연결을 옮기지 않는다. 기존 onLost 처리와 재시도 중복 방지는 유지한다.
- 선택은 현재 화면 세션에만 유지한다. 영구 저장, 자동 재접속, AirPlay 동작 변경은 범위 밖이다.

## 구현 완료 기준

- [LanSelectionTest](https://github.com/WaraGe/PadCast/blob/17ded7d0741a03707442261b6cffbe1d0a122ad4/tests/LanSelectionTest.java)에 위 시나리오를 추가한다. 재조회 후 표시 주소와 forStart가 모두 유선 202여야 한다.
- 부분 조회가 빈 목록인 경우와 Wi-Fi만 있는 경우, 재조회 순서가 뒤집힌 경우도 검증한다. 완전한 조회에서 유선이 실제로 사라지면 예전 핸들로 시작할 수 없어야 한다.
- 같은 IP를 다른 핸들이 재사용할 때 이전 바인딩을 거부한다. 최초 부분 조회 뒤 완전한 빈 목록이 오면 확인 중 상태가 끝나야 한다.
- 태블릿에서 설정 → 홈, 분할 화면 크기 변경, 키보드 탐색과 TalkBack을 확인한다. 주소와 변경 가능 여부가 일치하고 반복 조회로 동일 문구가 계속 낭독되지 않아야 한다.
- 구현 시 bash tests/test.sh와 APK 빌드를 실행하고 실기기 확인 여부를 별도로 기록한다.

[Android ConnectivityManager 공식 참조](https://developer.android.com/reference/android/net/ConnectivityManager#getLinkProperties(android.net.Network))에 따르면 네트워크 정보가 유효하지 않을 때 null이 올 수 있다. 예외로 표시된 부분 조회와 실제 연결 해제를 구분해 검증한다.

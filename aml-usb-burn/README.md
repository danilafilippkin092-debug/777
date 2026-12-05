# AML USB Burn Lab — preflight 0.1
This is the first, read-only Android module, not a firmware writer. It enumerates USB descriptors and checks Amlogic image v1/v2 structure, bounds and candidate CRC32. It never sends USB commands or writes to the target. A matching USB VID/PID or IMG CRC is not proof of board compatibility.
Container layout reference: https://github.com/superna9999/pyamlboot/blob/master/pyamlboot/amlimage.py (GPL-2.0 OR MIT, SaluteDevices / JetHome, 2024). Original Windows binaries and firmware are not included.
Next: implement Android USB transport with permission and reconnection handling, verified ADNL/S4 stage identification, exact board/secure-boot checks, and tested writing/verification. No destructive defaults.

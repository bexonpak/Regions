# Wireless debugging components

Regions is released under GPL-3.0. The wireless debugging feature uses the following unmodified upstream libraries:

- [LibADB Android 3.1.1](https://github.com/MuntashirAkon/libadb-android/tree/3.1.1), Copyright 2021 Muntashir Al-Islam. Available under GPL-3.0-or-later or [Apache-2.0](https://github.com/MuntashirAkon/libadb-android/tree/3.1.1/LICENSES).
- [SPAKE2-Java 2.2.1](https://github.com/MuntashirAkon/spake2-java/tree/2.2.1), LGPL-3.0, with upstream source and license notices. The Android artifact contains the upstream native pairing implementation. Users may rebuild Regions with a compatible modified library using the included Gradle source.
- [Conscrypt 2.5.3](https://github.com/google/conscrypt/tree/2.5.3), Apache-2.0 and bundled third-party notices in the upstream distribution.
- [Bouncy Castle Java 1.81](https://github.com/bcgit/bc-java/tree/r1rv81), including bcprov, bcpkix and bcutil, [Bouncy Castle license](https://www.bouncycastle.org/about/license/).

The exact source versions and licensing terms are available at the links above. Regions does not modify these libraries or provide a general-purpose ADB terminal.

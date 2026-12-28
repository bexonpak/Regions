![Jdk 11](https://img.shields.io/badge/Jdk-11-brightgreen)
![Gradle 7.0.3](https://img.shields.io/badge/Gradle-7.0.3-brightgreen)
![app: Compile SDK 31](https://img.shields.io/badge/:app%20Android%20Compile%20Sdk-31-brightgreen)
![lib: Compile SDK 30](https://img.shields.io/badge/:lib%20Android%20Compile%20Sdk-30-brightgreen)
![Kotlin 1.5.31](https://img.shields.io/badge/Kotlin-1.5.31-brightgreen)

Regions
======
A tool to modify the Android system language.

⚠️Require
--------
| Name             | Version |
|------------------|---------|
| Gradle           | 7.0     |
| Gradle Jdk       | 11      |
| :app Compile Sdk | 31      |
| :lib Compile Sdk | 30      |

How to use
--------
On Android 7.0 (API 24) or later, install and start [Shizuku](https://shizuku.rikka.app/).
Open the permission instructions in Regions, select **Grant with Shizuku**, and
approve the Shizuku authorization request. Regions grants only its own
`CHANGE_CONFIGURATION` permission. If Shizuku is unavailable or authorization
fails, use the original manual ADB instructions. The manual path remains
available on Android 5.0–6.0 (API 21–23).

On Android 11 (API 30) or later, you can also choose **Wi-Fi ADB** in the
permission instructions. Enable Wireless debugging in Developer options and
select **Pair device with pairing code**. Keep the system dialog open, pull
down the notification shade, and reply to the Regions notification with
the six-digit code. Regions connects only to this phone, grants only its own
language configuration permission, and disconnects. You can then turn off
Wireless debugging and remove the Regions entry from Paired devices.
Notifications must be enabled for Regions. USB ADB and Shizuku remain available.


Look here [https://note.bexonbai.com/android-custom-ui-lacks-language-in-settings-1762da](https://note.bexonbai.com/android-custom-ui-lacks-language-in-settings-1762da)

License
-------
    Copyright (C) 2020  Bexon Pak

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.
# SPDX-FileCopyrightText: 2026 ybblab
# SPDX-License-Identifier: Apache-2.0

cmake_minimum_required(VERSION 3.22.1)
project(remote_shell LANGUAGES C)

add_executable(remote_shell shell_launcher.c)
# PackageManager extracts executable files from the APK's lib/<abi>/ entries.
set_target_properties(remote_shell PROPERTIES OUTPUT_NAME libremote_shell.so)
target_compile_options(remote_shell PRIVATE -Wall -Wextra -Werror)

# asm/ — x86-64 原生汇编校验模块

GNU as（`.intel_syntax noprefix`）编写的 Windows x64 原生 PE32+ 程序，由 C 外壳 `main.c`
解析命令行参数并调用汇编函数，Node 后端 `system.js` 通过 `spawnSync` 调用并解析 stdout 最后一行 JSON。

## 文件

| 文件 | 作用 |
| --- | --- |
| `verify.s` | 两个导出函数的汇编实现（Intel 语法，Win64 ABI） |
| `main.c` | 命令行外壳：参数校验、调用汇编函数、输出 JSON |
| `build.ps1` | 编译链接 + PE 位数校验 + 基准/边界/非法参数自检 |
| `verify.exe` | 编译产物（由 `build.ps1` 重新生成） |

## 导出函数与调用约定（Microsoft x64 ABI）

| C 声明 | 参数寄存器 | 返回值 |
| --- | --- | --- |
| `uint32_t verify_code(uint32_t cents)` | `ecx` = cents | `eax` |
| `int credit_score(int completed, int cancelled, int listed)` | `ecx`=completed, `edx`=cancelled, `r8d`=listed | `eax` |

- 调用方预留 32 字节影子空间；本模块只使用易失寄存器（`eax/ecx/edx/r8d`），不触碰非易失寄存器。
- 符号名保持不变，供 `main.c` 以 `extern` 声明链接。

## 算法口径（勿改动，Java 统计服务按同一口径计算信用分）

### verify_code（MurmurHash3 fmix32 终混，32 位无符号运算）

```
x = cents * 0x9E3779B1
x ^= x >> 13
x *= 0x85EBCA6B
x ^= x >> 16
x *= 0xC2B2AE35
x ^= x >> 15
code = "SG-" + (x % 10000) 左补零到 4 位
```

### credit_score（限幅 `[0, 150]`）

```
score = 100 + completed*5 - cancelled*3 + listed
score = clamp(score, 0, 150)
```

## 命令行契约

```
verify.exe <cents>
  → {"engine":"x86-64-asm","input_cents":<uint32>,"code":"SG-xxxx","raw":<uint32>}

verify.exe --credit <completed> <cancelled> <listed>
  → {"engine":"x86-64-asm","credit":<int>}

verify.exe            # 无参数：usage JSON，退出码 0
```

- `cents`：纯数字非负整数，范围 `0 ~ 4294967295`；信用分三个参数为非负整数。
- 非数字、负数、带符号/小数/空格/字母、超范围、缺参：JSON 错误写到 stderr，进程返回非零退出码；
  成功路径 stdout 只输出一行合法 JSON，不被错误信息污染。

## 构建与自检

```powershell
powershell -ExecutionPolicy Bypass -File asm/build.ps1
```

- 编译器优先 `D:\w64devkit\bin\gcc.exe`，不存在则回退 PATH 中的 `gcc`；
  编译参数 `-O2 -Wall -Wextra -Werror`。
- 编译后自动校验 PE 头：`Machine = 0x8664`（x86-64）、OptionalHeader Magic `0x20B`（PE32+）。
- 自检用例（任一失败即抛错、非零退出）：

| 输入 | 期望 |
| --- | --- |
| `19900` | `SG-7869`，raw `3039987869` |
| `--credit 3 1 5` | `117` |
| `--credit 3 0 5` | `120` |
| `--credit 0 100 0` | `0`（下界限幅） |
| `--credit 100 0 100` | `150`（上界限幅） |
| `abc` / 缺参 / 负数 / `4294967296` | 退出码 1，错误 JSON |

## 基准记录（当前实现实测）

| 输入 | 输出 |
| --- | --- |
| `verify.exe 19900` | `{"engine":"x86-64-asm","input_cents":19900,"code":"SG-7869","raw":3039987869}` |
| `verify.exe 199` | `{"engine":"x86-64-asm","input_cents":199,"code":"SG-8871","raw":3363498871}` |
| `verify.exe 0` | `{"engine":"x86-64-asm","input_cents":0,"code":"SG-0000","raw":0}` |
| `verify.exe --credit 3 1 5` | `{"engine":"x86-64-asm","credit":117}` |

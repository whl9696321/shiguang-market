# 拾光集市 · x86-64 原生汇编模块（GNU as，Intel 语法，Windows x64 ABI）
#
# 导出函数（由 main.c 声明并调用）：
#   uint32_t verify_code(uint32_t cents)                        —— 价格（分），返回 32 位校验值
#   int      credit_score(int completed, int cancelled, int listed) —— 卖家信用分
#
# Windows x64 调用约定（Microsoft x64 ABI）：
#   第 1 个整数参数 → rcx / ecx，第 2 个 → rdx / edx，第 3 个 → r8 / r8d
#   返回值 → rax / eax；调用方预留 32 字节影子空间；本模块仅使用易失寄存器
#   （eax/ecx/edx/r8d），不触碰任何非易失寄存器。
#
# 汇编/链接：见 build.ps1（调用 w64devkit 的 gcc，64 位 PE32+）

    .intel_syntax noprefix
    .text

# ---------------------------------------------------------------
# uint32_t verify_code(uint32_t cents)
#   算法：MurmurHash3 fmix32 终混函数（先乘黄金分割常数打散），全部 32 位无符号运算：
#       x = cents * 0x9E3779B1
#       x ^= x >> 13
#       x *= 0x85EBCA6B
#       x ^= x >> 16
#       x *= 0xC2B2AE35
#       x ^= x >> 15
#   参数：ecx = cents（Win64 第一个整数参数）
#   返回：eax
#   寄存器：eax = 工作值 x，edx = 右移临时值
# ---------------------------------------------------------------
    .p2align 4
    .globl verify_code
verify_code:
    mov     eax, ecx                # eax = cents
    imul    eax, eax, 0x9E3779B1    # x *= 黄金分割常数，打散相邻价格
    mov     edx, eax
    shr     edx, 13
    xor     eax, edx                # x ^= x >> 13
    imul    eax, eax, 0x85EBCA6B
    mov     edx, eax
    shr     edx, 16
    xor     eax, edx                # x ^= x >> 16
    imul    eax, eax, 0xC2B2AE35
    mov     edx, eax
    shr     edx, 15
    xor     eax, edx                # x ^= x >> 15
    ret

# ---------------------------------------------------------------
# int credit_score(int completed, int cancelled, int listed)
#   公式：score = 100 + completed*5 - cancelled*3 + listed
#   结果限幅到闭区间 [0, 150]（与 Java 统计服务同一口径，勿改动算法）
#   参数：ecx=completed, edx=cancelled, r8d=listed
#   返回：eax
#   寄存器：eax = 累加结果，ecx/edx/r8d 为入参（入口后即被复用）
# ---------------------------------------------------------------
    .p2align 4
    .globl credit_score
credit_score:
    mov     eax, 100
    imul    ecx, ecx, 5             # completed * 5
    imul    edx, edx, 3             # cancelled * 3
    add     eax, ecx                # + 完成单数 * 5
    add     eax, r8d                # + 在架商品数
    sub     eax, edx                # - 取消单数 * 3
    test    eax, eax
    jns     .Lnon_negative          # 负数 → 归零
    xor     eax, eax
.Lnon_negative:
    cmp     eax, 150
    jle     .Lcredit_done           # 超过 150 → 截到 150
    mov     eax, 150
.Lcredit_done:
    ret

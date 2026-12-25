# 拾光集市 · x86-64 原生汇编模块（GNU as，Intel 语法，Windows x64 ABI）
# 导出的两个函数由 main.c 声明并调用：
#   uint32_t verify_code(uint32_t cents)                       —— 输入价格（分），返回 32 位校验值
#   int      credit_score(int completed, int cancelled, int listed) —— 卖家信用分
# 汇编/链接：见 build.ps1（调用 w64devkit 的 gcc，64 位 PE）
    .intel_syntax noprefix
    .text

# ---------------------------------------------------------------
# uint32_t verify_code(uint32_t cents)
#   算法：MurmurHash3 的 fmix32 终混函数，用 x86-64 标量指令实现
#   x ^= x >> 13;  x *= 0x85EBCA6B;  x ^= x >> 16;  x *= 0xC2B2AE35;  x ^= x >> 15
#   参数：ecx = cents（Win64 第一个整数参数放在 ecx）
#   返回：eax
# ---------------------------------------------------------------
    .globl verify_code
verify_code:
    mov     eax, ecx                # eax = cents
    imul    eax, eax, 0x9E3779B1    # 乘黄金分割常数，打散相邻价格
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
#   score = 100 + completed * 5 - cancelled * 3 + listed * 1
#   结果限幅到 [0, 150]
#   参数：ecx=completed, edx=cancelled, r8d=listed  返回：eax
# ---------------------------------------------------------------
    .globl credit_score
credit_score:
    mov     eax, 100
    imul    ecx, ecx, 5
    imul    edx, edx, 3
    add     eax, ecx                # + 完成单数 * 5
    add     eax, r8d                # + 在架商品数
    sub     eax, edx                # - 取消单数 * 3
    test    eax, eax
    jns     .Lnon_negative          # 负数 → 归零
    xor     eax, eax
.Lnon_negative:
    cmp     eax, 150
    jle     .Ldone                  # 超过 150 → 截到 150
    mov     eax, 150
.Ldone:
    ret
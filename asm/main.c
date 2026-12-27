/* 拾光集市 · x86-64 汇编模块的 C 外壳：解析命令行参数 → 调用汇编写好的函数 → 输出 JSON
 * 用法：
 *   verify.exe <cents>                                    价格（分）→ 校验码
 *   verify.exe --credit <completed> <cancelled> <listed>  信用分
 *
 * 参数校验原则：
 *   - 非数字、负数、带符号、带小数/空格/字母、超出 uint32 范围、缺参：均判为非法，
 *     JSON 错误写到 stderr，进程返回非零退出码（不使用 atoi/strtoul 静默解析成 0）。
 *   - 成功路径的 stdout JSON 格式与后端 system.js 解析口径保持一致。
 */
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <errno.h>
#include <limits.h>

extern uint32_t verify_code(uint32_t cents);
extern int credit_score(int completed, int cancelled, int listed);

/* 严格解析：整串必须是纯数字的非负整数，不允许符号、小数、空格、字母等残留 */
static int parse_u32(const char *s, uint32_t *out) {
    if (s == NULL || *s == '\0') return 0;
    if (*s == '-' || *s == '+') return 0;
    for (const char *p = s; *p != '\0'; ++p) {
        if (*p < '0' || *p > '9') return 0;
    }
    errno = 0;
    char *end = NULL;
    unsigned long v = strtoul(s, &end, 10);
    if (errno == ERANGE || end == s || *end != '\0') return 0;
    if (v > UINT32_MAX) return 0;
    *out = (uint32_t)v;
    return 1;
}

/* 严格解析：整串必须是纯数字的非负整数，且落在 int 范围内 */
static int parse_count(const char *s, int *out) {
    if (s == NULL || *s == '\0') return 0;
    if (*s == '-' || *s == '+') return 0;
    for (const char *p = s; *p != '\0'; ++p) {
        if (*p < '0' || *p > '9') return 0;
    }
    errno = 0;
    char *end = NULL;
    long v = strtol(s, &end, 10);
    if (errno == ERANGE || end == s || *end != '\0') return 0;
    if (v < 0 || v > INT_MAX) return 0;
    *out = (int)v;
    return 1;
}

static void fail(const char *msg) {
    fprintf(stderr,
            "{\"engine\":\"x86-64-asm\",\"error\":\"%s\","
            "\"usage\":\"verify.exe <cents> | verify.exe --credit <completed> <cancelled> <listed>\"}\n",
            msg);
}

int main(int argc, char **argv) {
    /* 无参数：输出 usage JSON，退出码保持原有行为（0） */
    if (argc == 1) {
        printf("{\"engine\":\"x86-64-asm\",\"usage\":\"verify.exe <cents> | verify.exe --credit <completed> <cancelled> <listed>\"}\n");
        return 0;
    }

    if (strcmp(argv[1], "--credit") == 0) {
        if (argc != 5) {
            fail("参数缺失：--credit 需要 completed cancelled listed 三个非负整数");
            return 1;
        }
        int completed, cancelled, listed;
        if (!parse_count(argv[2], &completed)) { fail("completed 必须为非负整数"); return 1; }
        if (!parse_count(argv[3], &cancelled)) { fail("cancelled 必须为非负整数"); return 1; }
        if (!parse_count(argv[4], &listed))    { fail("listed 必须为非负整数");    return 1; }
        int score = credit_score(completed, cancelled, listed);
        printf("{\"engine\":\"x86-64-asm\",\"credit\":%d}\n", score);
        return 0;
    }

    if (argv[1][0] == '-') {
        fail("未知参数，用法见 usage");
        return 1;
    }

    uint32_t cents;
    if (!parse_u32(argv[1], &cents)) {
        fail("cents 必须为 0 ~ 4294967295 的非负整数");
        return 1;
    }
    uint32_t raw = verify_code(cents);
    printf("{\"engine\":\"x86-64-asm\",\"input_cents\":%u,\"code\":\"SG-%04u\",\"raw\":%u}\n",
           cents, raw % 10000u, raw);
    return 0;
}

/* 拾光集市 · x86-64 汇编模块的 C 外壳：解析命令行参数 → 调用汇编写好的函数 → 输出 JSON
 * 用法：
 *   verify.exe <cents>                              价格（分）→ 校验码
 *   verify.exe --credit <completed> <cancelled> <listed>  信用分
 */
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

extern uint32_t verify_code(uint32_t cents);
extern int credit_score(int completed, int cancelled, int listed);

int main(int argc, char **argv) {
    if (argc >= 2 && strcmp(argv[1], "--credit") == 0 && argc >= 5) {
        int completed = atoi(argv[2]);
        int cancelled = atoi(argv[3]);
        int listed = atoi(argv[4]);
        int score = credit_score(completed, cancelled, listed);
        printf("{\"engine\":\"x86-64-asm\",\"credit\":%d}\n", score);
        return 0;
    }
    if (argc >= 2) {
        unsigned long cents = strtoul(argv[1], NULL, 10);
        uint32_t raw = verify_code((uint32_t)cents);
        printf("{\"engine\":\"x86-64-asm\",\"input_cents\":%lu,\"code\":\"SG-%04u\",\"raw\":%u}\n",
               cents, raw % 10000u, raw);
        return 0;
    }
    printf("{\"engine\":\"x86-64-asm\",\"usage\":\"verify.exe <cents> | verify.exe --credit <completed> <cancelled> <listed>\"}\n");
    return 0;
}
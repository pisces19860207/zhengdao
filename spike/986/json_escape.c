/* 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。 */
/*
 * 986 spike：`json_escape` 的 C 移植 + ACSL 契约（Frama-C/WP 对比分支）。
 *
 * 口径差异（诚实记录，见交付报告 V3）：Rust 版按 Unicode `char` 迭代；
 * C 移植按字节处理——UTF-8 多字节序列的每个字节都 >= 0x80，既不是 ASCII
 * 特殊字符也不是控制字符，原样透传，故字节级口径对「无裸控制字符 / 无裸引号」
 * 这两条安全性质与 Rust 版等价。
 */

/*@
  requires 0 <= n <= 256;
  requires cap >= 6 * n;
  requires \valid_read(in + (0 .. n - 1));
  requires \valid(out + (0 .. cap - 1));
  assigns out[0 .. 6 * n - 1];
  ensures 0 <= \result <= 6 * n;
  ensures \forall integer i; 0 <= i < \result ==> (unsigned char)out[i] >= 0x20;
  ensures \forall integer i; 0 <= i < \result && out[i] == '"' ==>
            i > 0 && out[i - 1] == '\\';
*/
int json_escape_c(const char *in, int n, char *out, int cap)
{
    int j = 0;
    for (int i = 0; i < n; i++) {
        unsigned char c = (unsigned char)in[i];
        /*@
          loop invariant 0 <= i <= n;
          loop invariant 0 <= j <= 6 * i;
          loop invariant \forall integer k; 0 <= k < j ==> (unsigned char)out[k] >= 0x20;
          loop invariant \forall integer k; 0 <= k < j && out[k] == '"' ==>
                         k > 0 && out[k - 1] == '\\';
          loop assigns i, j, out[0 .. 6 * n - 1];
          loop variant n - i;
        */
        if (c == '"') {
            out[j++] = '\\';
            out[j++] = '"';
        } else if (c == '\\') {
            out[j++] = '\\';
            out[j++] = '\\';
        } else if (c == '\n') {
            out[j++] = '\\';
            out[j++] = 'n';
        } else if (c == '\r') {
            out[j++] = '\\';
            out[j++] = 'r';
        } else if (c == '\t') {
            out[j++] = '\\';
            out[j++] = 't';
        } else if (c < 0x20) {
            /* \u00XX 形态：6 字节，全是可打印 ASCII */
            unsigned char hi = (unsigned char)(c >> 4);
            unsigned char lo = (unsigned char)(c & 0xF);
            out[j++] = '\\';
            out[j++] = 'u';
            out[j++] = '0';
            out[j++] = '0';
            out[j++] = (char)(hi < 10 ? '0' + hi : 'a' + (hi - 10));
            out[j++] = (char)(lo < 10 ? '0' + lo : 'a' + (lo - 10));
        } else {
            out[j++] = (char)c;
        }
    }
    return j;
}

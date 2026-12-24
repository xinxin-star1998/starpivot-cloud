package cn.org.starpivot.generator.utils;

import java.nio.ByteBuffer;
import java.nio.charset.Charset;

/**
 * 类型转换器
 * <p>只保留代码生成链路实际使用的能力：分隔字符串转数组、对象按 UTF-8 转字符串。
 * 其它类型转换（数值、布尔、枚举、全角半角、金额大写等）此前由本类承载但全项目无调用，
 * 已移除；后续确有需要时在调用处直接使用 JDK 转换方法或新增具体方法，避免再次堆积未使用的通用转换集。</p>
 *
 * @author StarPivot
 */
public class Convert
{
    /**
     * 转换为String数组<br>
     * 使用英文逗号作为分隔符，空值返回空数组
     *
     * @param str 被转换的值
     * @return 结果
     */
    public static String[] toStrArray(String str)
    {
        if (StringUtils.isEmpty(str))
        {
            return new String[] {};
        }
        return toStrArray(",", str);
    }

    /**
     * 转换为String数组<br>
     *
     * @param split 分隔符
     * @param str 被转换的值
     * @return 结果
     */
    public static String[] toStrArray(String split, String str)
    {
        return str.split(split);
    }

    /**
     * 将对象转为 UTF-8 字符串<br>
     * 1、Byte数组和ByteBuffer会被转换为对应字符串 2、其它对象调用toString方法
     *
     * @param obj 对象
     * @return 字符串
     */
    public static String utf8Str(Object obj)
    {
        return str(obj, CharsetKit.CHARSET_UTF_8);
    }

    /**
     * 将对象转为字符串<br>
     * 1、Byte数组和ByteBuffer会被转换为对应字符串 2、其它对象调用toString方法
     *
     * @param obj 对象
     * @param charset 字符集
     * @return 字符串
     */
    public static String str(Object obj, Charset charset)
    {
        if (null == obj)
        {
            return null;
        }

        if (obj instanceof String)
        {
            return (String) obj;
        }
        else if (obj instanceof byte[])
        {
            return str((byte[]) obj, charset);
        }
        else if (obj instanceof Byte[])
        {
            Byte[] bytes = (Byte[]) obj;
            byte[] dest = new byte[bytes.length];
            for (int i = 0; i < bytes.length; i++)
            {
                dest[i] = bytes[i];
            }
            return str(dest, charset);
        }
        else if (obj instanceof ByteBuffer)
        {
            return str((ByteBuffer) obj, charset);
        }
        return obj.toString();
    }

    /**
     * 将byte数组转为字符串
     *
     * @param data byte数组
     * @param charset 字符集，如果此字段为空，则解码的结果取决于平台
     * @return 解码后的字符串
     */
    public static String str(byte[] data, Charset charset)
    {
        if (data == null)
        {
            return null;
        }
        if (null == charset)
        {
            return new String(data);
        }
        return new String(data, charset);
    }

    /**
     * 将编码的byteBuffer数据转换为字符串
     *
     * @param data 数据
     * @param charset 字符集，如果为空使用当前系统字符集
     * @return 字符串
     */
    public static String str(ByteBuffer data, Charset charset)
    {
        if (null == charset)
        {
            charset = Charset.defaultCharset();
        }
        return charset.decode(data).toString();
    }
}

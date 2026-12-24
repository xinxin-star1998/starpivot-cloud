package cn.org.starpivot.ai.domain.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("ai_config")
public class AiConfig {

    @TableId(type = IdType.AUTO)
    private Long configId;

    private String configName;

    private String botName;

    /** 以下可选项允许清空，需强制写入 null，否则更新时空值会被忽略 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String botAvatar;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String welcomeMessage;

    private String systemPrompt;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String defaultModel;

    private BigDecimal defaultTemperature;

    private Integer maxMemoryMessages;

    private String modelsJson;

    /** 是否启用 RAG：0是 1否 */
    private String ragEnabled;

    private Integer ragTopK;

    /** 是否默认：0是 1否 */
    private String isDefault;

    /** 状态：0正常 1停用 */
    private String status;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;

    private String createBy;

    private LocalDateTime createTime;

    private String updateBy;

    private LocalDateTime updateTime;
}

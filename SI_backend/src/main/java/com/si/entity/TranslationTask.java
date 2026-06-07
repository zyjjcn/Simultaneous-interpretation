package com.si.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("translation_task")
public class TranslationTask {
    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    @Size(max = 10, message = "源语言代码不能超过10位")
    private String sourceLang;

    @Size(max = 10, message = "目标语言代码不能超过10位")
    private String targetLang;

    private Integer status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
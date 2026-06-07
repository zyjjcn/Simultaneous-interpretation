package com.si.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("translation_record")
public class TranslationRecord {
    @TableId(type = IdType.AUTO)
    private Long id;

    @NotNull(message = "任务ID不能为空")
    private Long taskId;

    @NotBlank(message = "原文不能为空")
    @Size(max = 2000, message = "原文长度不能超过2000")
    private String originalText;

    @Size(max = 2000, message = "译文长度不能超过2000")
    private String translatedText;

    private Long startTime;
    private Long endTime;
    private LocalDateTime createdAt;
}
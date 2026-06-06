package com.si.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("translation_record")
public class TranslationRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long taskId;
    private String originalText;
    private String translatedText;
    private Long startTime;
    private Long endTime;
    private LocalDateTime createdAt;
}

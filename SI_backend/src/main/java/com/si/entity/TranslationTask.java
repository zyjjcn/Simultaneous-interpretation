package com.si.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("translation_task")
public class TranslationTask {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String sourceLang;
    private String targetLang;
    private Integer status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

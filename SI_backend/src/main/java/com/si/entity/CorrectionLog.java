package com.si.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("correction_log")
public class CorrectionLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long recordId;
    private String oldTranslatedText;
    private String newTranslatedText;
    private String correctionReason;
    private LocalDateTime createdAt;
}

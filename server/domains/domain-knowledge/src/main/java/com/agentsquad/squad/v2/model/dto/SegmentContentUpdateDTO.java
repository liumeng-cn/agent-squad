package com.agentsquad.squad.v2.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 切片内容更新请求
 * <p>
 * 人工修正切片正文后重新计算摘要，并把切片状态回退为待索引。
 */
@Data
public class SegmentContentUpdateDTO {
    /**
     * 预期修订号
     */
    @PositiveOrZero
    private Long revision;

    /**
     * 切片正文
     */
    @NotBlank
    @Size(max = 65535)
    private String content;
}

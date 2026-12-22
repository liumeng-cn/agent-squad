package com.agentsquad.squad.v2.model.bo;

import lombok.Data;

import java.util.Map;

/**
 * 技能包解析结果
 * <p>
 * 保存解压后的相对路径与内容、入口元数据与包内文件数量，供落盘与版本定格使用。
 */
@Data
public class SkillPackageBO {
    /**
     * 包内相对路径到文件内容的映射
     */
    private Map<String, byte[]> entries;

    /**
     * 入口文档相对路径
     */
    private String entryFile;

    /**
     * 入口元数据
     */
    private SkillFrontmatterBO frontmatter;

    /**
     * 包内文件数量
     */
    private int fileCount;
}

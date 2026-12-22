package com.agentsquad.squad.v2;

import com.agentsquad.squad.v2.model.bo.ModelCapabilitiesBO;
import com.agentsquad.squad.v2.model.bo.ModelMultimodalParamsBO;
import com.agentsquad.squad.v2.model.bo.ResolvedModelSpecBO;
import com.agentsquad.squad.v2.converter.ModelConfigConverter;
import com.agentsquad.squad.v2.model.po.ModelConfigPO;
import com.agentsquad.squad.v2.model.vo.ModelConfigVO;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 模型配置转换单元测试
 * <p>
 * 验证多模态新字段在视图与运行时规格间的透传，以及老发布快照缺失新字段时的默认补齐。
 */
class ModelConfigConverterTest {
    @Test
    void toResolvedSpecPassesThroughMultimodalFields() {
        ModelConfigPO model = new ModelConfigPO();
        model.setModelId(10L);
        model.setProvider(com.agentsquad.squad.v2.enums.ModelProvider.LM_STUDIO);
        model.setSupportsImageInput(Boolean.TRUE);
        model.setCapabilitiesJson(ModelCapabilitiesBO.of(true));
        ModelMultimodalParamsBO params = ModelMultimodalParamsBO.defaults();
        params.setMaxImagesPerCall(8);
        model.setMultimodalParamsJson(params);

        ResolvedModelSpecBO spec = ModelConfigConverter.toResolvedSpec(model);

        assertThat(spec.getSupportsImageInput()).isTrue();
        assertThat(spec.getCapabilitiesJson().getSupportsImageInput()).isTrue();
        assertThat(spec.getMultimodalParamsJson().getMaxImagesPerCall()).isEqualTo(8);
    }

    @Test
    void toVOPassesThroughMultimodalFields() {
        ModelConfigPO model = new ModelConfigPO();
        model.setModelId(10L);
        model.setProvider(com.agentsquad.squad.v2.enums.ModelProvider.LM_STUDIO);
        model.setSupportsImageInput(Boolean.TRUE);
        model.setCapabilitiesJson(ModelCapabilitiesBO.of(true));
        model.setMultimodalParamsJson(ModelMultimodalParamsBO.defaults());

        ModelConfigVO view = ModelConfigConverter.toVO(model, 0);

        assertThat(view.getSupportsImageInput()).isTrue();
        assertThat(view.getCapabilitiesJson().getSupportsImageInput()).isTrue();
        assertThat(view.getMultimodalParamsJson().getPreferredImageFormat()).isEqualTo("jpeg");
    }

    @Test
    void fromSnapshotFillsDefaultsForLegacySnapshotWithoutMultimodalFields() {
        Map<String, Object> legacySnapshot = new HashMap<>();
        legacySnapshot.put("modelId", 10L);
        legacySnapshot.put("modelName", "老模型");
        legacySnapshot.put("modelIdentifier", "legacy-model");

        ResolvedModelSpecBO spec = ModelConfigConverter.fromSnapshot(legacySnapshot);

        assertThat(spec.getModelName()).isEqualTo("老模型");
        assertThat(spec.getSupportsImageInput()).isFalse();
        assertThat(spec.getCapabilitiesJson()).isNotNull();
        assertThat(spec.getCapabilitiesJson().getSupportsImageInput()).isFalse();
        assertThat(spec.getMultimodalParamsJson()).isNotNull();
        assertThat(spec.getMultimodalParamsJson().getMaxImagesPerCall()).isEqualTo(4);
        assertThat(spec.getMultimodalParamsJson().getPreferredImageFormat()).isEqualTo("jpeg");
    }

    @Test
    void fromSnapshotPreservesCompleteMultimodalFields() {
        ResolvedModelSpecBO source = new ResolvedModelSpecBO();
        source.setModelId(10L);
        source.setModelName("视觉模型");
        source.setSupportsImageInput(Boolean.TRUE);
        source.setCapabilitiesJson(ModelCapabilitiesBO.of(true));
        ModelMultimodalParamsBO params = ModelMultimodalParamsBO.defaults();
        params.setMaxImageWidth(2048);
        source.setMultimodalParamsJson(params);

        ResolvedModelSpecBO restored = ModelConfigConverter.fromSnapshot(ModelConfigConverter.toSnapshot(source));

        assertThat(restored.getSupportsImageInput()).isTrue();
        assertThat(restored.getCapabilitiesJson().getSupportsImageInput()).isTrue();
        assertThat(restored.getMultimodalParamsJson().getMaxImageWidth()).isEqualTo(2048);
    }
}

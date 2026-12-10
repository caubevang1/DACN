package vn.musicbox.llm.provider;

import java.util.List;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.stereotype.Component;

/**
 * Creates the starter's Gemini client on the first model call instead of at startup. The client refuses to be built
 * without an API key, which would stop the whole application; this way only AI work fails, with the message of
 * {@link GeminiProvider#missingConfig()}.
 */
@Component
public class GeminiLazyClient implements BeanFactoryPostProcessor {

    private static final List<String> BEANS = List.of("googleGenAiClient", "googleGenAiChatModel",
            "googleGenAiCachedContentService");

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory factory) {
        BEANS.stream().filter(factory::containsBeanDefinition)
                .forEach(name -> factory.getBeanDefinition(name).setLazyInit(true));
    }
}

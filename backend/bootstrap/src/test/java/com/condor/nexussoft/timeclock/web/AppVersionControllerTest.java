package com.condor.nexussoft.timeclock.web;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Lee el application.yml real: comprueba también los nombres de las variables de entorno. */
class AppVersionControllerTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(AppVersionController.class);

    @Test
    void sin_configurar_no_hay_aviso_pero_si_enlaces() {
        runner.run(ctx -> MockMvcBuilders.standaloneSetup(ctx.getBean(AppVersionController.class)).build()
                .perform(get("/api/v1/app-version"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.android.latest").value(""))
                .andExpect(jsonPath("$.ios.minimum").value(""))
                .andExpect(jsonPath("$.android.url").value(
                        "https://play.google.com/store/apps/details?id=com.condor.nexussoft.timeclock"))
                .andExpect(jsonPath("$.ios.url").value("https://apps.apple.com/mx/app/nexus-time/id6809998232")));
    }

    @Test
    void cada_tienda_lleva_su_version() {
        runner.withPropertyValues("APP_ANDROID_LATEST=1.1.12", "APP_ANDROID_MINIMUM=1.1.11", "APP_IOS_LATEST=1.1.10")
                .run(ctx -> MockMvcBuilders.standaloneSetup(ctx.getBean(AppVersionController.class)).build()
                        .perform(get("/api/v1/app-version"))
                        .andExpect(jsonPath("$.android.latest").value("1.1.12"))
                        .andExpect(jsonPath("$.android.minimum").value("1.1.11"))
                        .andExpect(jsonPath("$.ios.latest").value("1.1.10"))
                        .andExpect(jsonPath("$.ios.minimum").value("")));
    }
}

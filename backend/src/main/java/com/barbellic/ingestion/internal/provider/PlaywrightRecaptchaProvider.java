package com.barbellic.ingestion.internal.provider;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

@Component
public class PlaywrightRecaptchaProvider {

    private final RestClient restClient = RestClient.builder()
        .baseUrl("https://api.hevyapp.com")
        .build();

    public HevyTokens login(String email, String password) {
        String recaptchaToken = fetchRecaptchaToken();
        return callHevyLoginApi(email, password, recaptchaToken);
    }

    private String fetchRecaptchaToken() {
        try (Playwright playwright = Playwright.create()) {
            Browser browser = playwright.chromium().launch(
                new BrowserType.LaunchOptions()
                    .setHeadless(true)
                    .setArgs(List.of("--disable-blink-features=AutomationControlled"))
            );
            BrowserContext context = browser.newContext(new Browser.NewContextOptions()
                .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36")
            );
            Page page = context.newPage();
            page.navigate("https://www.hevy.com/login", new Page.NavigateOptions().setTimeout(15000));
            // 1. Wait until Google reCAPTCHA Enterprise script is initialized
            page.waitForFunction(
                "() => typeof window.grecaptcha !== 'undefined' && typeof window.grecaptcha.enterprise !== 'undefined'",
                null,
                new Page.WaitForFunctionOptions().setTimeout(10000)
            );
            // 2. Execute reCAPTCHA Enterprise with Hevy's site key
            String script = """
                () => new Promise((resolve, reject) => {
                    window.grecaptcha.enterprise.ready(() => {
                        window.grecaptcha.enterprise.execute('6LfkQG0jAAAAANTrIkVXKPfSPHyJnt4hYPWqxh0R', { action: 'login' })
                            .then(resolve)
                            .catch(reject);
                    });
                })
                """;
            return (String) page.evaluate(script);
        }
    }
    private HevyTokens callHevyLoginApi(String email, String password, String recaptchaToken) {
        var payload = Map.of(
            "emailOrUsername", email,
            "password", password,
            "recaptchaToken", recaptchaToken,
            "useAuth2_0", true
        );
        JsonNode response = restClient.post()
            .uri("/login")
            .header("x-api-key", "shelobs_hevy_web")
            .header("Hevy-Platform", "web")
            .contentType(MediaType.APPLICATION_JSON)
            .body(payload)
            .retrieve()
            .body(JsonNode.class);
        if (response == null || !response.has("access_token")) {
            throw new IllegalStateException("Hevy API response missing access_token");
        }
        String accessToken = response.path("access_token").asText();
        String refreshToken = response.path("refresh_token").asText(null);
        String userId = response.path("user_id").asText();
        return new HevyTokens(accessToken, refreshToken, userId);
    }
}

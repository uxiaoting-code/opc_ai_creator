package com.opc.server.ai.langchain;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** LangChain4j AI 层的运行配置。 */
@Component
@ConfigurationProperties(prefix = "opc.ai.langchain")
public class LangChain4jProperties {

    private boolean enabled = true;
    private String mode = "mock";
    private String baseUrl = "https://api.openai.com/v1";
    private String apiKey = "";
    private String modelName = "gpt-4o-mini";
    private double temperature = 0.3;
    private int maxOutputTokens = 4096;
    private int timeoutSeconds = 60;
    private int memoryWindow = 12;
    private boolean mockFallbackEnabled = true;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getMode() { return mode; }
    public void setMode(String mode) { this.mode = mode; }
    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
    public String getApiKey() { return apiKey; }
    public void setApiKey(String apiKey) { this.apiKey = apiKey; }
    public String getModelName() { return modelName; }
    public void setModelName(String modelName) { this.modelName = modelName; }
    public double getTemperature() { return temperature; }
    public void setTemperature(double temperature) { this.temperature = temperature; }
    public int getMaxOutputTokens() { return maxOutputTokens; }
    public void setMaxOutputTokens(int maxOutputTokens) { this.maxOutputTokens = maxOutputTokens; }
    public int getTimeoutSeconds() { return timeoutSeconds; }
    public void setTimeoutSeconds(int timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }
    public int getMemoryWindow() { return memoryWindow; }
    public void setMemoryWindow(int memoryWindow) { this.memoryWindow = memoryWindow; }
    public boolean isMockFallbackEnabled() { return mockFallbackEnabled; }
    public void setMockFallbackEnabled(boolean mockFallbackEnabled) { this.mockFallbackEnabled = mockFallbackEnabled; }
}

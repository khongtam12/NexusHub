package iuh.fit.conversationservice.service;

import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class EmailTemplateRenderer {

    public String render(String template, Map<String, String> variables) {
        if (template == null) {
            return "";
        }

        String rendered = template;

        if (variables != null) {
            for (Map.Entry<String, String> entry : variables.entrySet()) {
                rendered = rendered.replace(
                        "{{" + entry.getKey() + "}}",
                        entry.getValue() != null ? entry.getValue() : ""
                );
            }
        }

        return rendered.replaceAll("\\{\\{[^}]+}}", "");
    }
}

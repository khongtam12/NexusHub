package iuh.fit.conversationservice.strategy;

import iuh.fit.conversationservice.model.AssignmentMethod;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class AssignmentStrategyFactory {

    private final Map<AssignmentMethod, AssignmentStrategy> strategyMap;

    public AssignmentStrategyFactory(List<AssignmentStrategy> strategies) {
        this.strategyMap = strategies.stream()
                .collect(Collectors.toMap(AssignmentStrategy::getMethod, Function.identity()));
    }

    public AssignmentStrategy getStrategy(AssignmentMethod method) {
        AssignmentStrategy strategy = strategyMap.get(method);
        if (strategy == null) {
            return strategyMap.get(AssignmentMethod.MANUAL);
        }
        return strategy;
    }
}

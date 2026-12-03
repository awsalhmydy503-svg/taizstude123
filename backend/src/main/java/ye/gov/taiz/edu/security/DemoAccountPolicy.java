package ye.gov.taiz.edu.security;

import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class DemoAccountPolicy {
    private static final Set<String> SEED_USERS=Set.of(
        "admin.taiz","dir.mudhaffar","principal.thawra","teacher.sabri","teacher.taizzi",
        "student.ahmed","student.yousef","student.shaab","exam.committee","guardian.ali",
        "student.sara","supervisor.taiz","noc.engineer");
    private final boolean allowDemo;
    public DemoAccountPolicy(@Value("${TAIZ_ALLOW_DEMO_ACCOUNTS:false}") boolean allowDemo) {
        this.allowDemo=allowDemo;
    }
    public boolean permits(String username) {
        return username!=null && (allowDemo || !SEED_USERS.contains(username));
    }
}

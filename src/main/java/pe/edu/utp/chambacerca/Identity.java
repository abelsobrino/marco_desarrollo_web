package pe.edu.utp.chambacerca;
import java.util.UUID;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
@Component
public class Identity {
 public UUID current(JwtAuthenticationToken token){return UUID.fromString(token.getToken().getSubject());}
}

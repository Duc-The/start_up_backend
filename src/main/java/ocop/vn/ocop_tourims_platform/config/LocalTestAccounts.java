package ocop.vn.ocop_tourims_platform.config;

import java.util.*;
import lombok.RequiredArgsConstructor;
import ocop.vn.ocop_tourims_platform.entity.*;
import ocop.vn.ocop_tourims_platform.repository.*;
import ocop.vn.ocop_tourims_platform.repository.management.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates one login per role on the local profile so permissions can be tested. Accounts only:
 * no business or content is seeded; real data comes from the Admin import.
 */
@Component @Profile("local") @Order(100) @RequiredArgsConstructor
public class LocalTestAccounts implements ApplicationRunner {
  private final UserRepository users;
  private final RoleRepository roles;
  private final UserManagementRepository administration;
  private final PasswordEncoder passwords;
  @Value("${local-test.password:Ocop@123456}") private String password;
  @Override @Transactional public void run(ApplicationArguments args) {
    administration.lockAdministration();
    for(String code:List.of("CUSTOMER","PARTNER","ADMIN")) {
      String email=code.toLowerCase(Locale.ROOT)+"@ocop.local";
      if(users.findByEmailIgnoreCase(email).isPresent()) continue;
      User u=new User();u.setEmail(email);u.setDisplayName(switch(code){case "ADMIN"->"Quản trị OCOP GO";case "PARTNER"->"Đối tác OCOP GO";default->"Khách hàng OCOP GO";});
      u.setPasswordHash(passwords.encode(password));u.addRole(roles.findByCode(code).orElseThrow(),null);users.saveAndFlush(u);
    }
  }
}

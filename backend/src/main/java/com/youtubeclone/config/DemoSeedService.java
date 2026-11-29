package com.youtubeclone.config;

import com.youtubeclone.domain.channel.ChannelEntity;
import com.youtubeclone.domain.user.RoleEntity;
import com.youtubeclone.domain.user.UserEntity;
import com.youtubeclone.repository.ChannelRepository;
import com.youtubeclone.repository.RoleRepository;
import com.youtubeclone.repository.UserRepository;
import com.youtubeclone.service.SlugService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

@Configuration
@Profile("seed")
public class DemoSeedService {

    @Bean
    CommandLineRunner runSeed(
            DemoUserSeeder userSeeder,
            DemoVideoSeeder videoSeeder,
            ConfigurableApplicationContext context
    ) {
        return args -> {
            userSeeder.seed();
            videoSeeder.seed();
            System.exit(SpringApplication.exit(context, () -> 0));
        };
    }

    @Service
    @Profile("seed")
    static class DemoUserSeeder {

        private static final Logger log = LoggerFactory.getLogger(DemoUserSeeder.class);

        private final UserRepository userRepository;
        private final RoleRepository roleRepository;
        private final ChannelRepository channelRepository;
        private final PasswordEncoder passwordEncoder;
        private final SlugService slugService;
        private final String demoPassword;

        DemoUserSeeder(
                UserRepository userRepository,
                RoleRepository roleRepository,
                ChannelRepository channelRepository,
                PasswordEncoder passwordEncoder,
                SlugService slugService,
                @Value("${DEMO_USER_PASSWORD:demo12345}") String demoPassword
        ) {
            this.userRepository = userRepository;
            this.roleRepository = roleRepository;
            this.channelRepository = channelRepository;
            this.passwordEncoder = passwordEncoder;
            this.slugService = slugService;
            this.demoPassword = demoPassword;
        }

        @Transactional
        void seed() {
            createIfMissing("demo@example.com", "Demo User", "USER");
            createIfMissing("mod@example.com", "Moderator", "MODERATOR");
            createIfMissing("admin@example.com", "Admin", "ADMIN");
            log.info("Demo users seeded (password from DEMO_USER_PASSWORD)");
        }

        private void createIfMissing(String email, String displayName, String roleName) {
            if (userRepository.existsByEmailIgnoreCase(email)) {
                return;
            }
            RoleEntity role = roleRepository.findByName(roleName)
                    .orElseThrow(() -> new IllegalStateException("Role missing: " + roleName));

            UserEntity user = new UserEntity();
            user.setEmail(email);
            user.setPasswordHash(passwordEncoder.encode(demoPassword));
            user.setDisplayName(displayName);
            user.setRoles(Set.of(role));
            userRepository.save(user);

            ChannelEntity channel = new ChannelEntity();
            channel.setUserId(user.getId());
            channel.setTitle(displayName + " Channel");
            channel.setSlug(slugService.uniqueChannelSlug(displayName, channelRepository::existsBySlug));
            channelRepository.save(channel);
        }
    }
}
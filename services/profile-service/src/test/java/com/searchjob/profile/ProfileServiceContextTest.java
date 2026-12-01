package com.searchjob.profile;

import com.searchjob.profile.adapter.out.persistence.repository.CertificateMongoRepository;
import com.searchjob.profile.adapter.out.persistence.repository.EducationMongoRepository;
import com.searchjob.profile.adapter.out.persistence.repository.ExperienceMongoRepository;
import com.searchjob.profile.adapter.out.persistence.repository.ProfileMongoRepository;
import com.searchjob.profile.adapter.out.persistence.repository.ResumeMongoRepository;
import com.searchjob.profile.application.port.in.CertificateUseCases;
import com.searchjob.profile.application.port.in.EducationUseCases;
import com.searchjob.profile.application.port.in.ExperienceUseCases;
import com.searchjob.profile.application.port.in.ProfileUseCases;
import com.searchjob.profile.application.port.in.ResumeUseCases;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.context.support.DirtiesContextTestExecutionListener;

import java.lang.reflect.Proxy;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(ProfileServiceContextTest.StubMongoRepositoriesConfig.class)
@TestExecutionListeners({
        DependencyInjectionTestExecutionListener.class,
        DirtiesContextTestExecutionListener.class
})
class ProfileServiceContextTest {

    @Autowired
    private ProfileUseCases profileUseCases;

    @Autowired
    private EducationUseCases educationUseCases;

    @Autowired
    private ExperienceUseCases experienceUseCases;

    @Autowired
    private CertificateUseCases certificateUseCases;

    @Autowired
    private ResumeUseCases resumeUseCases;

    @Test
    void contextLoadsAndWiresAllCleanArchitectureUseCases() {
        assertThat(profileUseCases).isNotNull();
        assertThat(educationUseCases).isNotNull();
        assertThat(experienceUseCases).isNotNull();
        assertThat(certificateUseCases).isNotNull();
        assertThat(resumeUseCases).isNotNull();
    }

    @TestConfiguration
    static class StubMongoRepositoriesConfig {

        @Bean
        ProfileMongoRepository profileMongoRepository() {
            return stubRepo(ProfileMongoRepository.class);
        }

        @Bean
        EducationMongoRepository educationMongoRepository() {
            return stubRepo(EducationMongoRepository.class);
        }

        @Bean
        ExperienceMongoRepository experienceMongoRepository() {
            return stubRepo(ExperienceMongoRepository.class);
        }

        @Bean
        CertificateMongoRepository certificateMongoRepository() {
            return stubRepo(CertificateMongoRepository.class);
        }

        @Bean
        ResumeMongoRepository resumeMongoRepository() {
            return stubRepo(ResumeMongoRepository.class);
        }

        @SuppressWarnings("unchecked")
        private static <T> T stubRepo(Class<T> type) {
            return (T) Proxy.newProxyInstance(
                    type.getClassLoader(),
                    new Class<?>[]{type},
                    (proxy, method, args) -> {
                        if ("toString".equals(method.getName())) {
                            return type.getSimpleName() + "Proxy";
                        }
                        if (Optional.class.equals(method.getReturnType())) {
                            return Optional.empty();
                        }
                        if (boolean.class.equals(method.getReturnType())) {
                            return false;
                        }
                        return null;
                    }
            );
        }
    }
}

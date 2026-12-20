package com.santosdev.financecontrol;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest
class FinanceControlApplicationTests {

	@DynamicPropertySource
	static void banco(DynamicPropertyRegistry propriedades) {
		PostgresDeTeste.registrar(propriedades);
	}

	@Test
	void contextLoads() {
	}

}

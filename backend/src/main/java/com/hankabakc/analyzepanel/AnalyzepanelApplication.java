package com.hankabakc.analyzepanel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@org.springframework.scheduling.annotation.EnableScheduling
public class AnalyzepanelApplication {

	private static final Logger log = LoggerFactory.getLogger(AnalyzepanelApplication.class);

	public static void main(String[] args) {
		SpringApplication.run(AnalyzepanelApplication.class, args);
		log.info("#########################################");
		log.info("##         UYGULAMA BASLATILDI         ##");
		log.info("#########################################");
	}

}

package io.github.gabrielmartins7.carteira.login;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class LoginController {

	private final LoginService loginService;

	LoginController(LoginService loginService) {
		this.loginService = loginService;
	}

	/** POST, e não GET: a senha vai no corpo. Na URL, ela ficaria no histórico e nos logs de acesso. */
	@PostMapping("/login")
	TokenDTO entrar(@Valid @RequestBody LoginDTO login) {
		return loginService.entrar(login);
	}

}

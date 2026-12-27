import { Body, Controller, Param, ParseIntPipe, Patch, Post } from '@nestjs/common';
import { AuthService } from './auth.service';
import { LoginDto, SetStudentPasswordDto, StudentRegistrationDto } from './auth.dto';

@Controller('auth')
export class AuthController {
  constructor(private readonly auth: AuthService) {}

  @Post('login') login(@Body() body: LoginDto) { return this.auth.login(body); }
  @Post('register') register(@Body() body: StudentRegistrationDto) { return this.auth.registerStudent(body); }
  @Patch('students/:id/password') setStudentPassword(@Param('id', ParseIntPipe) id: number, @Body() body: SetStudentPasswordDto) {
    return this.auth.setStudentPassword(id, body);
  }
}

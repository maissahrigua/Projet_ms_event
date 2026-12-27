import { IsEmail, IsNotEmpty, IsString, MinLength } from 'class-validator';

export class LoginDto {
  @IsEmail()
  email: string;

  @IsString()
  @MinLength(8)
  password: string;
}

export class StudentRegistrationDto {
  @IsString() @IsNotEmpty() nom: string;
  @IsString() @IsNotEmpty() prenom: string;
  @IsEmail() email: string;
  @IsString() @MinLength(8) password: string;
}

export class SetStudentPasswordDto {
  @IsString()
  @MinLength(8)
  password: string;
}

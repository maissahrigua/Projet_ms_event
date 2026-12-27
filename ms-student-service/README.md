# CampusLife Student Service (MS1)

Service REST NestJS consacré aux étudiants et à leur profil. Les données sont stockées dans PostgreSQL. Les paramètres HTTP sont vérifiés par le `ValidationPipe` global; les champs inconnus sont refusés.

## Stack et structure

- Node.js 24, npm, NestJS 12, TypeScript
- TypeORM et PostgreSQL 18
- Docker Compose pour PostgreSQL et le service

```text
src/
├── students/
│   ├── dto/          # Entrées validées
│   ├── entities/     # Student et StudentProfile
│   ├── students.controller.ts
│   └── students.service.ts
├── app.module.ts
└── main.ts
test/                 # Tests HTTP isolés, sans base réelle
```

`Student.email` est unique. Un étudiant possède au plus un profil; la clé étrangère du profil est liée à l’étudiant. La suppression en cascade est configurée côté base si un étudiant est supprimé. Aucun endpoint DELETE n’est actuellement défini.

## Démarrer

Dans `C:\Users\HP\CampusLife\ms-student-service` :

```powershell
docker compose up --build -d
docker compose ps
```

Cela utilise le conteneur `campuslife-postgres`, le service `campuslife-student-service` et le volume persistant `postgres_data`. Les ports publiés sont limités à la machine locale : API `127.0.0.1:3000`, PostgreSQL `127.0.0.1:5433`. Ne supprimez pas le volume pour réinitialiser les tests.

Pour démarrer NestJS directement sur l’hôte, renseigner `.env` à partir de `.env.example` uniquement lors d’une nouvelle installation, puis :

```powershell
npm ci
npm run start:dev
```

Les valeurs du fichier exemple visent PostgreSQL sur l’hôte (`DB_HOST=localhost`, `DB_PORT=5433`). Dans Compose, ces variables sont remplacées pour utiliser `postgres:5432`. `DB_SYNCHRONIZE=false` désactive l’ajustement automatique du schéma; les migrations versionnées le remplacent. `DB_MIGRATIONS_RUN=true` exécute les migrations au démarrage. La migration initiale crée les tables absentes sans remplacer celles déjà présentes et n’a pas de rollback automatique qui pourrait supprimer des données.

Les identifiants de `.env` sont ignorés par Git. Ne copiez pas un `.env.example` par-dessus un fichier local existant.

## API

Base URL : `http://localhost:3000`. Les réponses utilisent JSON.

| Méthode | Route | Résultat |
|---|---|---|
| GET | `/` | Réponse simple de disponibilité |
| POST | `/students` | Crée un étudiant (`201`) |
| GET | `/students` | Liste les étudiants (`200`) |
| GET | `/students/{id}` | Lit un étudiant (`200`, `404` si absent) |
| PUT | `/students/{id}` | Modifie ses champs (`200`, `404` si absent) |
| PATCH | `/students/{id}/status` | Change le statut (`200`, `404` si absent) |
| POST | `/students/{id}/profile` | Crée son profil (`201`, `404` étudiant absent, `409` profil existant) |
| GET | `/students/{id}/profile` | Lit son profil (`200`, `404` absent) |
| PUT | `/students/{id}/profile` | Modifie son profil (`200`, `404` absent) |

Étudiant :

```json
{
  "nom": "Diallo",
  "prenom": "Awa",
  "email": "awa@example.test",
  "statut": "ACTIF"
}
```

Le statut accepté est `ACTIF` ou `INACTIF`. Il est facultatif à la création; la valeur par défaut est `ACTIF`.

Profil :

```json
{
  "filiere": "Informatique",
  "niveauEtude": "Licence 2",
  "departement": "Sciences",
  "telephone": "+221700000000",
  "photoUrl": "https://example.test/avatar.jpg",
  "bio": "Étudiant en informatique"
}
```

Les champs du profil sont facultatifs; leurs longueurs sont limitées par DTO. Un corps invalide ou un champ inconnu donne `400`. La création d’un email déjà utilisé donne `409`.

Exemples :

```powershell
Invoke-RestMethod http://localhost:3000/students
Invoke-RestMethod http://localhost:3000/students/1

$student = @{
  nom = 'Diallo'
  prenom = 'Awa'
  email = 'awa@example.test'
  statut = 'ACTIF'
} | ConvertTo-Json

Invoke-RestMethod -Method Post -Uri http://localhost:3000/students `
  -ContentType 'application/json' -Body $student
```

## Vérifications

Depuis ce dossier :

```powershell
npm run build
npm run lint
npm test -- --runInBand
npm run test:e2e -- --runInBand
npm audit --omit=dev
```

Les tests e2e construisent une application Nest de test avec un service simulé. Ils testent le routage et la validation sans importer `AppModule`, sans se connecter à PostgreSQL et sans modifier les étudiants présents.

L’audit npm des dépendances de production ne signale aucun avis. L’audit complet conserve des avis modérés dans la chaîne Jest/glob. Des remplacements compatibles corrigent les avis élevés `tmp` et `undici`; l’installation forcée qui ferait régresser Jest n’est pas utilisée.

## Limites actuelles

L’API ne comporte pas de mécanisme d’authentification ou de rôles. Les ports Compose sont donc publiés uniquement sur `127.0.0.1`. Ne rendez pas ces endpoints accessibles à d’autres machines avant d’ajouter une authentification et des règles d’accès adaptées aux données étudiantes. Aucun appel vers le microservice Event, service d’inscription ou API Gateway n’est implémenté dans ce dépôt.
# Authentification CampusLife

`POST /auth/register` creates an account with a password (minimum 8 characters); `POST /auth/login` returns a four-hour HS256 Bearer token with role `STUDENT` or `ADMIN`. Passwords are hashed with bcrypt. Existing student records remain intact and keep a nullable password hash; their owners can set a password by creating a new account with another unique email, or an administrator can manage the record.

An administrator can set a password for an existing account with `PATCH /auth/students/{id}/password` and a `{ "password": "..." }` body.

The additive `AddStudentPasswordHash20261130010000` migration only adds a nullable column. `JWT_SECRET` (32+ characters), `ADMIN_EMAIL`, and `ADMIN_PASSWORD` are local environment values and must not be committed. Student service explicitly registers/heartbeats with Eureka when enabled.

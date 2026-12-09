 create type manager as enum('MANAGER', '' );
create table users
(
    id    uuid         not null unique,
    name  varchar(100) not null,
    email varchar(255) not null unique,
    cpf   varchar(11)  not null unique,
    phone varchar(11) not null unique,
	password varchar(255) not null,
   role manager not null
);

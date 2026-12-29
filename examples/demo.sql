create database demo
use demo
create table Produit (String nom, double prix, int stock, Date ajout)
insert into Produit values (Clavier,49.90,12,2026-01-10)
insert into Produit values (Souris,19.50,25,2026-01-11)
insert into Produit values (Ecran,179.99,7,2026-01-12)
show databases
show tables
select * from Produit
select nom,prix from Produit order by prix asc
select * from Produit where stock=12 or stock=7
select sum(prix) total from Produit
select avg(prix) moyenne from Produit
select min(prix) minimum from Produit
select max(prix) maximum from Produit
select * from Produit limite 1 2
exit

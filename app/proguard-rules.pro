# Reglas de R8 para la versión publicada. Las librerías usadas traen las suyas.

# Los nombres de las clases y de los métodos se quedan como están: el informe del último cierre inesperado
# (app/cierres/RegistroCierres) los enseña, y con nombres cambiados («a.b.c») no se sabría dónde falló la app.
# R8 sigue quitando y optimizando lo que no se usa.
-dontobfuscate

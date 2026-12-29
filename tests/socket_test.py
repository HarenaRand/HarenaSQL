"""Vérification client/serveur sur 127.0.0.1, avec des données fictives."""
import os
from pathlib import Path
import shutil
import socket
import subprocess
import tempfile
import time

root = Path(__file__).resolve().parents[1]
java = str(Path(os.environ['JAVA_HOME']) / 'bin/java') if os.environ.get('JAVA_HOME') else shutil.which('java')
with tempfile.TemporaryDirectory(prefix='harenasql-socket-') as temp:
    command = [java, '-cp', str(root / 'build/classes') + os.pathsep + '.']
    server = subprocess.Popen(command + ['Server'], cwd=temp, stdout=subprocess.PIPE,
                              stderr=subprocess.STDOUT, text=True)
    try:
        for attempt in range(40):
            try:
                connection = socket.create_connection(('127.0.0.1', 5000), timeout=5)
                break
            except OSError:
                if server.poll() is not None:
                    raise RuntimeError(server.stdout.read())
                time.sleep(0.1)
        else:
            raise RuntimeError('Serveur non disponible')
        with connection, connection.makefile('rw', encoding='utf-8') as stream:
            assert stream.readline().strip() == '[HarenaSQL]>'

            def ask(query):
                stream.write(query + '\n')
                stream.flush()
                lines = []
                while True:
                    line = stream.readline()
                    if not line:
                        raise RuntimeError('Connexion interrompue')
                    if line.strip() == '[HarenaSQL]>':
                        return ''.join(lines)
                    lines.append(line)

            assert 'database create' in ask('create database reseau')
            assert 'selected' in ask('use reseau')
            assert 'table create' in ask('create table Produit (String nom,int stock)')
            assert '1 line insert' in ask('insert into Produit values (Fictif,5)')
            assert 'Fictif' in ask('select * from Produit')
            assert 'Erreur' in ask('select * from Produit where absent=5')
            assert 'Fictif' in ask('select * from Produit')
            stream.write('exit\n')
            stream.flush()
            assert stream.readline() == ''
        client = subprocess.run(command + ['Client'], cwd=temp,
                                input='use reseau\nselect * from Produit\nexit\n',
                                capture_output=True, text=True, timeout=10)
        assert client.returncode == 0 and 'Fictif' in client.stdout, client.stdout + client.stderr
        assert '[HarenaSQL]> database reseau selected\n' in client.stdout, repr(client.stdout)
        assert '[HarenaSQL]>\n' not in client.stdout, repr(client.stdout)
        assert client.stdout.endswith('[HarenaSQL]> '), repr(client.stdout)
        assert (Path(temp) / 'db.db').is_file()
        assert (Path(temp) / 'reseau/reseau.tb').is_file()
        print('Socket, client Java et invite sur la même ligne : OK')
    finally:
        server.terminate()
        server.wait(timeout=5)

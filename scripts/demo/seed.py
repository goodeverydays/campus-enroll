"""Initialize an empty disposable CampusEnroll database with synthetic coursework data."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import secrets
import subprocess


NAMES = (
    '陈予安 周书晴 林景川 许知言 沈若宁 何星禾 宋清和 顾雨桐 唐允之 苏听澜 陆芷晴 江予白 '
    '蒋明澈 程思齐 梁南乔 温晓棠 白静语 孟南星 方亦宁 罗清妍 谢怀远 邵语晨 丁墨然 贺新雨 '
    '金洛宁 叶松言 戴书临 韩清遥 薛云舒 喻知夏 夏远舟 齐楚宁 彭若溪 程望舒 柳亦然 段青禾'
).split()


def sql(statement):
    result = subprocess.run(
        ['docker', 'compose', 'exec', '-T', 'mysql', 'sh', '-c',
         'exec mysql -ucampus_app -p"$MYSQL_PASSWORD" --default-character-set=utf8mb4 -NB'],
        input=statement, text=True, capture_output=True, check=False,
    )
    if result.returncode:
        raise SystemExit('MySQL rejected the demo fixture. Check Compose health and use an empty disposable database.')
    return result.stdout.strip()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--disposable-local', action='store_true', required=True)
    parser.add_argument('--output', type=Path, required=True, help='Private file outside the repository')
    args = parser.parse_args()
    path = args.output.resolve()
    if path.is_relative_to(Path(__file__).resolve().parents[2]):
        raise SystemExit('Keep generated credentials outside the repository.')
    import bcrypt

    existing = sql("SELECT code_hash FROM campus_auth.local_student_invitation WHERE student_no='DEMO000';")
    if path.exists():
        if path.stat().st_mode & 0o077:
            raise SystemExit('The credential file must be private.')
        keys = json.loads(path.read_text())
    elif existing:
        raise SystemExit('Use the original private credentials file for an existing fixture.')
    else:
        keys = {role: secrets.token_urlsafe(24) for role in ('student', 'teacher1', 'teacher2', 'admin')}
        keys['invite'] = secrets.token_urlsafe(32)
        fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        with os.fdopen(fd, 'w') as f:
            json.dump(keys, f)
    digest = hashlib.sha256(keys['invite'].encode()).hexdigest()
    if existing:
        if existing != digest:
            raise SystemExit('Credentials do not match this fixture.')
        counts = sql("""
SELECT COUNT(*) FROM campus_student.student WHERE legacy_student_id LIKE 'coursework-demo-%';
SELECT COUNT(*) FROM campus_enrollment.enrollment WHERE course_id=1700003 AND student_id BETWEEN 1700101 AND 1700136;
SELECT COUNT(*) FROM campus_course.course_offering
WHERE course_id=1700003 AND ((section_no='01' AND teacher_id=1700001) OR (section_no='02' AND teacher_id=1700002));
""")
        if counts != '37\n36\n2':
            raise SystemExit('The demo fixture has changed. Its data was preserved.')
        print('Existing demo fixture and credentials retained.')
        return

    if sql("""SELECT
 (SELECT COUNT(*) FROM campus_auth.admin_account) +
 (SELECT COUNT(*) FROM campus_student.student) +
 (SELECT COUNT(*) FROM campus_course.course) +
 (SELECT COUNT(*) FROM campus_enrollment.enrollment);""") != '0':
        raise SystemExit('Demo initialization requires an empty disposable database.')

    students = ',\n'.join(
        f"({1700100+i},'coursework-demo-{i:03d}','DEMO{i:03d}','{name}',1700000,1700000,2026)"
        for i, name in enumerate(['顾一诺', *NAMES])
    )
    enrollments = ',\n'.join(
        f'({1700100+i},1700003,{1700004 if i <= 24 else 1700005},1700000)'
        for i in range(1, 37)
    )

    def password(role):
        return bcrypt.hashpw(keys[role].encode(), bcrypt.gensalt()).decode()

    sql(f"""
START TRANSACTION;
INSERT INTO campus_student.department (id,code,name) VALUES (1700000,'COURSEWORK','演示学院');
INSERT INTO campus_student.major (id,department_id,code,name) VALUES (1700000,1700000,'COURSEWORKCS','软件工程');
INSERT INTO campus_student.student (id,legacy_student_id,student_no,name,department_id,major_id,grade_year)
VALUES {students};
INSERT INTO campus_course.semester (id,code,name,starts_on,ends_on,enrollment_starts_at,enrollment_ends_at,status)
VALUES (1700000,'COURSEWORK','期末演示学期',CURDATE()-INTERVAL 1 DAY,CURDATE()+INTERVAL 120 DAY,
 NOW()-INTERVAL 1 DAY,NOW()+INTERVAL 1 DAY,'ENROLLMENT_OPEN');
INSERT INTO campus_course.teacher (id,teacher_no,name)
VALUES (1700001,'COURSEWORK-A','许清远'),(1700002,'COURSEWORK-B','林语宁');
INSERT INTO campus_course.course (id,code,name,credits,total_hours,status)
VALUES (1700003,'DEMO-CS101','数据库系统实践',2,32,'ACTIVE');
INSERT INTO campus_course.course_offering (id,course_id,semester_id,teacher_id,section_no,capacity,selected_count,status)
VALUES (1700004,1700003,1700000,1700001,'01',30,24,'OPEN'),(1700005,1700003,1700000,1700002,'02',20,12,'OPEN');
INSERT INTO campus_course.course_schedule (offering_id,day_of_week,start_section,end_section,location,start_week,end_week)
VALUES (1700004,2,1,2,'实验楼 201',1,16),(1700005,4,3,4,'实验楼 302',1,16);
INSERT INTO campus_enrollment.enrollment (student_id,course_id,offering_id,semester_id)
VALUES {enrollments};
INSERT INTO campus_auth.admin_account VALUES(1,'video-admin','{password("admin")}');
INSERT INTO campus_auth.teacher_account VALUES
(1700001,'video-teach-a','{password("teacher1")}'),(1700002,'video-teach-b','{password("teacher2")}');
INSERT INTO campus_auth.local_student_invitation (student_id,student_no,code_hash,expires_at)
VALUES (1700100,'DEMO000','{digest}',UTC_TIMESTAMP()+INTERVAL 1 DAY);
COMMIT;
""")
    print('Synthetic demo initialized. 01: 24 students. 02: 12 students.')


if __name__ == '__main__':
    main()

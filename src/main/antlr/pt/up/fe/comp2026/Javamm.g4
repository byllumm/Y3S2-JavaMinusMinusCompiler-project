grammar Javamm;

@header {
    package pt.up.fe.comp2026;
}

CLASS : 'class' ;
INT : 'int' ;
VOID : 'void';
STATIC : 'static' ;
RETURN : 'return' ;
PACKAGE: 'package';
IMPORT: 'import';
PUBLIC: 'public';
PRIVATE: 'private';
PROTECTED: 'protected';

IF: 'if';
ELSE: 'else';

DO: 'do';
WHILE: 'while';
FOR: 'for';

NEW: 'new';
LENGTH: 'length';

INTEGER : '0' | [1-9][0-9]* ;
ID : [a-zA-Z_$][a-zA-Z0-9_$]* ;

WS : [ \t\n\r\f]+ -> skip ;

SINGLE_COMMENT: '//' ~[\r\n]*-> skip;
BLOCK_COMMENT : '/*' .*? '*/' -> skip;


program
    : packageDecl importDecl* classNode=classDecl EOF
    ;

importDecl:
    IMPORT path+=ID ('.' path+=ID)* ';'
;

//package is mandatory
packageDecl
    : PACKAGE path += ID ('.' path +=ID)* ';'
    ;

classDecl
    : CLASS name=ID ('extends' superClass=ID)?
        '{'
        (varDecl | methodDecl)*
        '}'
    ;

varDecl
    : type name=ID ('=' expr)? ';'
    ;

param
    : typeNode = type name=ID
;

type
    : (name=INT | name=VOID | name='boolean' | name=ID) (arrayDims+='[' ']')*
    ;

methodDecl
    : (visibility=(PUBLIC | PRIVATE | PROTECTED))? (isStatic=STATIC)?
        type name=ID
        '(' (param (',' param)*)? ')'
        '{' varDecl* stmt* '}'
    ;

stmt
    : var = ID '=' expr ';'                                                                             #AssignStmt
    | var = ID ('[' index = expr ']')+ '=' value = expr ';'                                             #ArrayAssignStmt
    | expr ';'                                                                                          #ExprStmt
    | RETURN expr? ';'                                                                                  #ReturnStmt
    | IF '(' expr ')' stmt (ELSE stmt)?                                                                 #IfStmt
    | WHILE '(' expr ')' stmt                                                                           #WhileStmt
    | FOR '(' (initVar=ID '=' expr)? ';' expr? ';' (updateVar=ID '=' expr)? ')' stmt             #ForStmt
    | DO stmt WHILE '(' cond=expr ')' ';'                                                               #DoWhileStmt
    | '{' varDecl* stmt* '}'                                                                            #BlockStmt
    ;


expr
    : '(' expr ')'                                                  #ParenthesisExpr
    | NEW INT '[' ']' '{' (expr (',' expr)*)? '}'                   #ArrayInitExpr
    | NEW INT ('[' expr ']')+ (empty+='[' ']')*                     #NewArrayExpr //arrays with at least one predifined size
    | NEW INT (empty+='[' ']')+                                     #NewArrayExpr //arrays without predifined size
    | NEW className=ID '(' (expr (',' expr)*)? ')'                  #NewObjectExpr
    | method=ID '(' (expr (',' expr)*)? ')'                         #ImplicitCallExpr
    | expr '.' method=ID '(' (expr (',' expr)*)? ')'                #MethodCallExpr
    | expr '.' field=ID                                             #FieldAccessExpr
    | expr '[' index=expr ']'                                       #ArrayAccessExpr
    | expr '.' LENGTH                                               #LengthExpr
    | op=('+' | '-' | '++' | '--') expr                             #UnaryPrefixExpr
    | op='!' expr                                                   #NegationExpr
    | expr op=('*' | '/' | '%') expr                                #BinaryExpr
    | expr op=('+' | '-') expr                                      #BinaryExpr
    | expr op=('<' | '>' | '>=' | '<=') expr                        #BinaryExpr
    | expr op=('==' | '!=') expr                                    #BinaryExpr
    | expr op='&&' expr                                             #BinaryExpr
    | expr op='||' expr                                             #BinaryExpr
    | value='this'                                                  #ThisExpr
    | value=INTEGER                                                 #IntegerLiteral
    | value='true'                                                  #BooleanLiteral
    | value='false'                                                 #BooleanLiteral
    | name=ID                                                       #VarRefExpr
    ;